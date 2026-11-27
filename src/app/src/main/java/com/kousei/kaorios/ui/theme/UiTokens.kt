@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.kousei.kaorios.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Shape

private val LocalUiColors = staticCompositionLocalOf { lightColorScheme() }
private val LocalUiTypography = staticCompositionLocalOf { Typography }
@Immutable
internal data class UiShapes(
    val extraSmall: Shape, val small: Shape, val medium: Shape, val large: Shape, val extraLarge: Shape
)
private val ExpressiveUiShapes = UiShapes(ExpressiveShapes.extraSmall, ExpressiveShapes.small,
    ExpressiveShapes.medium, ExpressiveShapes.large, ExpressiveShapes.extraLarge)
private val LocalUiShapes = staticCompositionLocalOf { ExpressiveUiShapes }
private val LocalUiMotion = staticCompositionLocalOf { MotionScheme.standard() }

/** Shared semantic values; native design-system behavior stays inside its own theme. */
internal object KaoriosTheme {
    val colorScheme: ColorScheme @Composable get() = LocalUiColors.current
    val typography: androidx.compose.material3.Typography @Composable get() = LocalUiTypography.current
    val shapes: UiShapes @Composable get() = LocalUiShapes.current
    val motionScheme: MotionScheme @Composable get() = LocalUiMotion.current
}

@Composable
internal fun SharedUiTokens(
    colors: ColorScheme, typography: androidx.compose.material3.Typography,
    motion: MotionScheme, shapes: UiShapes = ExpressiveUiShapes, content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalUiColors provides colors,
        LocalUiTypography provides typography,
        LocalUiMotion provides motion,
        LocalUiShapes provides shapes,
        LocalContentColor provides colors.onSurface,
        LocalTextStyle provides typography.bodyLarge
    ) { content() }
}
