package com.kousei.kaorios.ui.glass

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle

/**
 * Switch colors thích ứng [LocalUiStyle]:
 *  - [UiStyle.GRADIENT] / [UiStyle.LIQUID_GLASS]: thumb trắng, track màu accent (tím) → Switch
 *    không chìm vào nền sáng bóng/kính.
 *  - Floating / MD3: dùng màu mặc định của theme.
 */
@Composable
fun kaoriosSwitchColors(): SwitchColors {
    val style = LocalUiStyle.current
    if (style != UiStyle.GRADIENT && style != UiStyle.LIQUID_GLASS) return SwitchDefaults.colors()
    val dark = isSystemInDarkTheme()
    // Accent tím rực cho track khi checked — khớp với gradient palette, nổi rõ trên card glass.
    val accent = if (dark) Color(0xFFB69BFF) else Color(0xFF5E3AD7)
    return SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = accent,
        checkedBorderColor = Color.Transparent,
        checkedIconColor = accent,
        uncheckedThumbColor = if (dark) Color(0xFFBDBDC4) else Color.White,
        uncheckedTrackColor = if (dark) Color(0x40FFFFFF) else Color(0x28000000),
        uncheckedBorderColor = if (dark) Color(0x40FFFFFF) else Color(0x33000000),
        uncheckedIconColor = MaterialTheme.colorScheme.onSurface
    )
}
