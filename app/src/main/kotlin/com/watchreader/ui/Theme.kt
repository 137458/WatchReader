package com.watchreader.ui

import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor as M3LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.watchreader.core.DisplayMode
import androidx.wear.compose.material3.LocalContentColor as WearLocalContentColor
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

/**
 * 纯黑深红低蓝光夜视色彩档：OLED 息屏黑底与高对比度暖红阶前景，
 * 满足 WCAG 4.5+ 可读对比度并补齐 Material 3 全量色彩角色。
 */
private val NightRed = darkColorScheme(
    primary = Color(0xFFFF7A66),
    onPrimary = Color(0xFF330502),
    primaryContainer = Color(0xFF5C140E),
    onPrimaryContainer = Color(0xFFFFCEC6),
    inversePrimary = Color(0xFF8C1D14),
    secondary = Color(0xFFE58C60),
    onSecondary = Color(0xFF301003),
    secondaryContainer = Color(0xFF52200D),
    onSecondaryContainer = Color(0xFFFFD6C2),
    tertiary = Color(0xFFE8A45C),
    onTertiary = Color(0xFF331B02),
    tertiaryContainer = Color(0xFF573208),
    onTertiaryContainer = Color(0xFFFFDFBA),
    background = Color.Black,
    onBackground = Color(0xFFFFB5A7),
    surface = Color(0xFF0E0202),
    onSurface = Color(0xFFFFB5A7),
    surfaceVariant = Color(0xFF2A0B0A),
    onSurfaceVariant = Color(0xFFD98779),
    surfaceTint = Color(0xFFFF7A66),
    inverseSurface = Color(0xFFFFDAD3),
    inverseOnSurface = Color(0xFF2B0705),
    error = Color(0xFFFF6E6E),
    onError = Color(0xFF380000),
    errorContainer = Color(0xFF6B0F0F),
    onErrorContainer = Color(0xFFFFD6D6),
    outline = Color(0xFF9E554B),
    outlineVariant = Color(0xFF4F221C),
    scrim = Color.Black,
    surfaceBright = Color(0xFF421212),
    surfaceDim = Color(0xFF0A0101),
    surfaceContainer = Color(0xFF1D0606),
    surfaceContainerHigh = Color(0xFF280909),
    surfaceContainerHighest = Color(0xFF340D0D),
    surfaceContainerLow = Color(0xFF140404),
    surfaceContainerLowest = Color.Black,
    primaryFixed = Color(0xFFFFCEC6),
    primaryFixedDim = Color(0xFFFF7A66),
    onPrimaryFixed = Color(0xFF2D0402),
    onPrimaryFixedVariant = Color(0xFF5C140E),
    secondaryFixed = Color(0xFFFFD6C2),
    secondaryFixedDim = Color(0xFFE58C60),
    onSecondaryFixed = Color(0xFF2B0E02),
    onSecondaryFixedVariant = Color(0xFF52200D),
    tertiaryFixed = Color(0xFFFFDFBA),
    tertiaryFixedDim = Color(0xFFE8A45C),
    onTertiaryFixed = Color(0xFF2D1602),
    onTertiaryFixedVariant = Color(0xFF573208)
)

private const val LIGHT_SYSTEM_BAR_SCRIM = 0xE6FFFFFF.toInt()
private const val DARK_SYSTEM_BAR_SCRIM = 0x801B1B1B.toInt()

internal fun isWatchDarkDisplay(mode: DisplayMode, systemDark: Boolean): Boolean = when (mode) {
    DisplayMode.LIGHT -> false
    DisplayMode.DARK, DisplayMode.NIGHT_RED -> true
    DisplayMode.SYSTEM -> systemDark
}

/**
 * 配置边到边透明系统栏并取消导航栏对比度遮罩，避免非 Wear OS 手表 ROM 在圆屏上下截出黑边。
 */
internal fun ComponentActivity.applyWatchSystemBarStyle(isDark: (Resources) -> Boolean) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT,
            isDark
        ),
        navigationBarStyle = SystemBarStyle.auto(
            LIGHT_SYSTEM_BAR_SCRIM,
            DARK_SYSTEM_BAR_SCRIM,
            isDark
        )
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
    }
}

/**
 * 隐藏手表窗口的系统状态栏与手势导航栏，仅允许边缘滑动临时呼出。
 */
internal fun Window.hideWatchSystemBars() {
    WindowCompat.getInsetsController(this, decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

internal fun watchColorScheme(mode: DisplayMode, systemDark: Boolean): ColorScheme = when (mode) {
    DisplayMode.LIGHT -> Light
    DisplayMode.DARK -> Dark
    DisplayMode.NIGHT_RED -> NightRed
    DisplayMode.SYSTEM -> if (systemDark) Dark else Light
}

internal fun watchColorScheme(dark: Boolean): ColorScheme = if (dark) Dark else Light

@Composable
fun WatchTheme(displayMode: DisplayMode, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    WatchThemeWithScheme(
        colors = watchColorScheme(displayMode, systemDark),
        darkTheme = isWatchDarkDisplay(displayMode, systemDark),
        content = content
    )
}

@Composable
fun WatchTheme(dark: Boolean, content: @Composable () -> Unit) {
    WatchThemeWithScheme(
        colors = watchColorScheme(dark),
        darkTheme = dark,
        content = content
    )
}

@Composable
private fun WatchThemeWithScheme(
    colors: ColorScheme,
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val activity = LocalActivity.current as? ComponentActivity
    if (activity != null) {
        DisposableEffect(activity, darkTheme) {
            activity.applyWatchSystemBarStyle { darkTheme }
            activity.window.hideWatchSystemBars()
            onDispose {}
        }
    }
    MaterialTheme(colorScheme = colors) {
        WearMaterialTheme(
            colorScheme = watchWearColorSchemeOf(colors),
            typography = watchWearTypography(),
            shapes = watchWearShapes(),
            motionScheme = MotionScheme.standard()
        ) {
            // Wear Compose 默认将 WearLocalContentColor 设为白色；同步为当前主题 onBackground，
            // 防止浅色模式下放在 Box/Column 内的 Wear Text 变成白底白字。
            CompositionLocalProvider(
                M3LocalContentColor provides colors.onBackground,
                WearLocalContentColor provides colors.onBackground
            ) {
                content()
            }
        }
    }
}
