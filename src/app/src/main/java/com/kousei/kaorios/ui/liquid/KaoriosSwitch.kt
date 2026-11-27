package com.kousei.kaorios.ui.liquid

import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.kousei.kaorios.ui.glass.kaoriosSwitchColors
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle

/**
 * Dispatcher switch — ở [UiStyle.LIQUID_GLASS] (và có [LocalLiquidBackdrop]) render
 * [LiquidSwitch] theo component gốc `LiquidToggle` của AndroidLiquidGlass; các theme khác dùng
 * Material3 [Switch] nguyên bản (kèm palette `kaoriosSwitchColors` cho Gradient/Floating).
 *
 * Call-site chỉ việc thay `Switch(...)` thành `KaoriosSwitch(...)` — API tương thích chỗ dùng
 * phổ biến nhất (checked / onCheckedChange / modifier / enabled).
 */
@Composable
fun KaoriosSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val style = LocalUiStyle.current
    val backdrop = LocalLiquidBackdrop.current
    if (style == UiStyle.LIQUID_GLASS && backdrop != null) {
        LiquidSwitch(
            checked = checked,
            onCheckedChange = { if (enabled && onCheckedChange != null) onCheckedChange(it) },
            modifier = modifier,
            enabled = enabled && onCheckedChange != null
        )
        return
    }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = kaoriosSwitchColors()
    )
}
