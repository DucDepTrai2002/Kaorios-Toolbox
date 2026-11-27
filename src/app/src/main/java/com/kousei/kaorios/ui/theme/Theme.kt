@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.kousei.kaorios.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

@Composable
fun KaoriosToolboxTheme(
    themeMode: String = "system",
    uiStyle: String = UiStyle.FLOATING,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val style = UiStyle.resolve(uiStyle)

    // Palette khoá cứng cho Nổi / Liquid Glass: nền xám, card trắng (light) / đen (dark).
    val colorScheme = buildFixedGlassColorScheme(darkTheme, style)

    val currentContent by rememberUpdatedState(content)
    val stablePage = remember { movableContentOf { currentContent() } }
    CompositionLocalProvider(
        LocalUiStyle provides style,
        LocalIsAppDarkTheme provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography
        ) {
            val shapes = MaterialTheme.shapes
            SharedUiTokens(colorScheme, Typography, MaterialTheme.motionScheme,
                UiShapes(shapes.extraSmall, shapes.small, shapes.medium, shapes.large, shapes.extraLarge)
            ) {
                stablePage()
            }
        }
    }
}

/**
 * Palette cố định phong cách iOS/OxygenOS: nền xám nhẹ, card trắng cho light; nền đen/xám đậm,
 * card đen cho dark. Primary khóa thành đen/trắng (mono) để không phụ thuộc dynamic color.
 */
private fun buildFixedGlassColorScheme(darkTheme: Boolean, uiStyle: String): ColorScheme {
    return if (darkTheme) {
        // Gradient và Liquid Glass đều muốn nền đen đặc để overlay/backdrop nổi rõ; Floating
        // dùng xám rất tối để card nổi nhưng nền không "đục".
        val bg = if (uiStyle == UiStyle.GRADIENT || uiStyle == UiStyle.LIQUID_GLASS)
            Color(0xFF000000) else Color(0xFF0C0C0E)
        darkColorScheme(
            primary = Color(0xFFFFFFFF),
            onPrimary = Color(0xFF000000),
            secondary = Color(0xFFEBEBF5),
            onSecondary = Color(0xFF000000),
            tertiary = Color(0xFFEBEBF5),
            onTertiary = Color(0xFF000000),
            background = bg,
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF1C1C1E),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF2C2C2E),
            onSurfaceVariant = Color(0x99EBEBF5),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF141416),
            surfaceContainer = Color(0xFF1C1C1E),
            surfaceContainerHigh = Color(0xFF2C2C2E),
            surfaceContainerHighest = Color(0xFF3A3A3C),
            outline = Color(0x33FFFFFF),
            outlineVariant = Color(0x14FFFFFF),
            error = Color(0xFFFF453A),
            onError = Color(0xFF000000),
            errorContainer = Color(0xFF3A0A08),
            onErrorContainer = Color(0xFFFFB4AB)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF000000),
            onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF3C3C43),
            onSecondary = Color(0xFFFFFFFF),
            tertiary = Color(0xFF3C3C43),
            onTertiary = Color(0xFFFFFFFF),
            background = Color(0xFFF2F2F7),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF000000),
            surfaceVariant = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0x993C3C43),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF2F2F7),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFF2F2F7),
            surfaceContainerHighest = Color(0xFFE5E5EA),
            outline = Color(0x33000000),
            outlineVariant = Color(0x0A000000),
            error = Color(0xFFFF3B30),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002)
        )
    }
}
