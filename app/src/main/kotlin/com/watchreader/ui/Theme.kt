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
    primary = Color(0xFF8EC5FF),
    onPrimary = Color(0xFF002E4F),
    primaryContainer = Color(0xFF1A3A54),
    onPrimaryContainer = Color(0xFFD2E8FF),
    inversePrimary = Color(0xFF0B5D94),
    secondary = Color(0xFF7AD6B7),
    onSecondary = Color(0xFF00382A),
    secondaryContainer = Color(0xFF164337),
    onSecondaryContainer = Color(0xFFB5F2DC),
    tertiary = Color(0xFFF6C677),
    onTertiary = Color(0xFF3E2A00),
    tertiaryContainer = Color(0xFF533C12),
    onTertiaryContainer = Color(0xFFFFE1AD),
    background = Color.Black,
    onBackground = Color(0xFFF2F4F8),
    surface = Color(0xFF0E1013),
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = Color(0xFF242830),
    onSurfaceVariant = Color(0xFFB2BAC6),
    surfaceTint = Color(0xFF8EC5FF),
    inverseSurface = Color(0xFFF6F8FA),
    inverseOnSurface = Color(0xFF121417),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5A181B),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF848D9A),
    outlineVariant = Color(0xFF313740),
    scrim = Color.Black,
    surfaceBright = Color(0xFF343943),
    surfaceDim = Color(0xFF0A0B0D),
    surfaceContainer = Color(0xFF1B1E24),
    surfaceContainerHigh = Color(0xFF242830),
    surfaceContainerHighest = Color(0xFF2F343E),
    surfaceContainerLow = Color(0xFF121418),
    surfaceContainerLowest = Color.Black,
    primaryFixed = Color(0xFFD2E8FF),
    primaryFixedDim = Color(0xFF8EC5FF),
    onPrimaryFixed = Color(0xFF001C33),
    onPrimaryFixedVariant = Color(0xFF004572),
    secondaryFixed = Color(0xFFB5F2DC),
    secondaryFixedDim = Color(0xFF7AD6B7),
    onSecondaryFixed = Color(0xFF002018),
    onSecondaryFixedVariant = Color(0xFF004B38),
    tertiaryFixed = Color(0xFFFFE1AD),
    tertiaryFixedDim = Color(0xFFF6C677),
    onTertiaryFixed = Color(0xFF261900),
    onTertiaryFixedVariant = Color(0xFF533C12)
)

private val Light = lightColorScheme(
    primary = Color(0xFF0B5D94),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2E8FF),
    onPrimaryContainer = Color(0xFF001C33),
    inversePrimary = Color(0xFF8EC5FF),
    secondary = Color(0xFF0E6B50),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB5F2DC),
    onSecondaryContainer = Color(0xFF002018),
    tertiary = Color(0xFF765616),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE1AD),
    onTertiaryContainer = Color(0xFF261900),
    background = Color(0xFFF7F8FA),
    onBackground = Color(0xFF121417),
    surface = Color.White,
    onSurface = Color(0xFF121417),
    surfaceVariant = Color(0xFFE0E5EC),
    onSurfaceVariant = Color(0xFF424A54),
    surfaceTint = Color(0xFF0B5D94),
    inverseSurface = Color(0xFF121417),
    inverseOnSurface = Color(0xFFF7F8FA),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF6E7782),
    outlineVariant = Color(0xFFC8D0DA),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFD9DFE7),
    surfaceContainer = Color(0xFFEBEFF4),
    surfaceContainerHigh = Color(0xFFE2E7EE),
    surfaceContainerHighest = Color(0xFFD8DFE8),
    surfaceContainerLow = Color(0xFFF2F4F7),
    surfaceContainerLowest = Color.White,
    primaryFixed = Color(0xFFD2E8FF),
    primaryFixedDim = Color(0xFF8EC5FF),
    onPrimaryFixed = Color(0xFF001C33),
    onPrimaryFixedVariant = Color(0xFF004572),
    secondaryFixed = Color(0xFFB5F2DC),
    secondaryFixedDim = Color(0xFF7AD6B7),
    onSecondaryFixed = Color(0xFF002018),
    onSecondaryFixedVariant = Color(0xFF004B38),
    tertiaryFixed = Color(0xFFFFE1AD),
    tertiaryFixedDim = Color(0xFFF6C677),
    onTertiaryFixed = Color(0xFF261900),
    onTertiaryFixedVariant = Color(0xFF533C12)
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
