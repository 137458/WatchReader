package com.watchreader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.ColorScheme as WearColorScheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.Shapes as WearShapes
import androidx.wear.compose.material3.Typography as WearTypography

internal fun Color.dim(): Color = lerp(this, Color.Black, 0.24f)

internal fun watchWearColorSchemeOf(scheme: androidx.compose.material3.ColorScheme): WearColorScheme =
    WearColorScheme(
        primary = scheme.primary,
        primaryDim = scheme.primary.dim(),
        primaryContainer = scheme.primaryContainer,
        onPrimary = scheme.onPrimary,
        onPrimaryContainer = scheme.onPrimaryContainer,
        secondary = scheme.secondary,
        secondaryDim = scheme.secondary.dim(),
        secondaryContainer = scheme.secondaryContainer,
        onSecondary = scheme.onSecondary,
        onSecondaryContainer = scheme.onSecondaryContainer,
        tertiary = scheme.tertiary,
        tertiaryDim = scheme.tertiary.dim(),
        tertiaryContainer = scheme.tertiaryContainer,
        onTertiary = scheme.onTertiary,
        onTertiaryContainer = scheme.onTertiaryContainer,
        surfaceContainerLow = scheme.surfaceContainerLow,
        surfaceContainer = scheme.surfaceContainer,
        surfaceContainerHigh = scheme.surfaceContainerHigh,
        onSurface = scheme.onSurface,
        onSurfaceVariant = scheme.onSurfaceVariant,
        outline = scheme.outline,
        outlineVariant = scheme.outlineVariant,
        background = scheme.background,
        onBackground = scheme.onBackground,
        error = scheme.error,
        errorDim = scheme.error.dim(),
        errorContainer = scheme.errorContainer,
        onError = scheme.onError,
        onErrorContainer = scheme.onErrorContainer
    )

internal fun watchWearTypography(): WearTypography = WearTypography().copy(
    arcLarge = CurvedTextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold),
    arcMedium = CurvedTextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    arcSmall = CurvedTextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    displayLarge = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontFeatureSettings = "tnum"),
    displayMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontFeatureSettings = "tnum"),
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
    labelMedium = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum"),
    bodyExtraSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum")
)

internal fun watchWearShapes(): WearShapes = WearShapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
)
