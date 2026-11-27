package com.kousei.kaorios.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/** `true` khi có file hình nền tùy chỉnh — dùng để làm Scaffold/toolbar trong suốt và hiện nền phía sau. */
val LocalAppWallpaperActive = compositionLocalOf { false }

/**
 * `true` nếu app đang ở chế độ dark (theo `themeMode` user chọn: light/dark/system). Các component
 * Liquid Glass đọc local này thay vì `isSystemInDarkTheme()` — nếu không thì khi user chọn "dark"
 * mà system đang light, các hardcode color như `containerColor` của `LiquidCard` / `LiquidToggle`
 * sẽ sai.
 */
val LocalIsAppDarkTheme = compositionLocalOf { false }

/** 0f..1f — độ “mờ” thẻ (giảm độ đục nền thẻ). */
val LocalCardDimAmount = compositionLocalOf { 0f }

/**
 * Ở Gradient mode: khi `false`, card render như FloatingCard (nền đặc trắng/đen); chỉ nền app
 * giữ gradient. Mặc định `true` (card cũng gradient).
 */
val LocalGradientCardsEnabled = compositionLocalOf { true }

/**
 * Giá trị được hỗ trợ: [UiStyle.FLOATING] / [UiStyle.LIQUID_GLASS].
 * Palette được khóa cố định (grey bg + white/black card) — không dùng
 * dynamic color hay accent tùy chỉnh.
 */
val LocalUiStyle = compositionLocalOf { UiStyle.FLOATING }

object UiStyle {
    const val MD3 = "md3"
    const val FLOATING = "floating"

    /**
     * Gradient phủ nền + thẻ; vẫn là palette xám/glass nhưng có overlay màu đậm. Trước đây hằng
     * này mang tên `LIQUID_GLASS` — đã rename sang `GRADIENT` để nhường tên cho theme Liquid
     * Glass thực sự (dùng Kyant backdrop) ở bên dưới.
     */
    const val GRADIENT = "gradient"

    /**
     * Liquid Glass thật — dùng [io.github.kyant0:backdrop] với Backdrop.Effect.LiquidGlass
     * (refraction + blur + highlights). Yêu cầu Android 13+ cho hiệu ứng đầy đủ; fallback
     * sang nền mờ trên API thấp hơn.
     */
    const val LIQUID_GLASS = "liquid_glass"

    fun resolve(value: String?): String = when (value) {
        LIQUID_GLASS -> LIQUID_GLASS
        else -> FLOATING
    }
}

fun isGlassStyle(style: String): Boolean =
    style == UiStyle.FLOATING || style == UiStyle.GRADIENT || style == UiStyle.LIQUID_GLASS

@Composable
fun appScaffoldContainerColor(): Color {
    if (LocalAppWallpaperActive.current) return Color.Transparent
    return when (LocalUiStyle.current) {
        // Liquid Glass vẽ gradient/wallpaper ở cấp MainScreen bên trong layerBackdrop; Scaffold
        // phải trong suốt để refraction/blur của card xuyên qua được.
        UiStyle.LIQUID_GLASS -> Color.Transparent
        UiStyle.FLOATING, UiStyle.GRADIENT -> MaterialTheme.colorScheme.background
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
}

@Composable
fun appTopBarContainerColor(): Color {
    if (LocalAppWallpaperActive.current) return Color.Transparent
    return when (LocalUiStyle.current) {
        UiStyle.LIQUID_GLASS -> Color.Transparent
        UiStyle.FLOATING, UiStyle.GRADIENT -> MaterialTheme.colorScheme.background
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
}

/**
 * Màu nền card cho Floating / Gradient / Liquid Glass: trắng tinh ở light, đen sậm ở dark.
 * MD3: dùng [androidx.compose.material3.ColorScheme.surfaceContainerHighest] như trước.
 */
@Composable
fun appCardContainerColor(): Color {
    return when (LocalUiStyle.current) {
        UiStyle.FLOATING, UiStyle.GRADIENT, UiStyle.LIQUID_GLASS ->
            MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
}
