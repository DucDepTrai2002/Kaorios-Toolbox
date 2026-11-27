package com.kousei.kaorios.ui.liquid

import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle

/**
 * Dispatcher slider — ở [UiStyle.LIQUID_GLASS] render [LiquidSlider] (thumb refraction + damped
 * drag + inner shadow như catalog gốc); các theme khác dùng Material3 [Slider] với
 * [liquidSliderColors] accent xanh. Signature khớp call-site phổ biến để swap dễ.
 */
@Composable
fun KaoriosSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true
) {
    val style = LocalUiStyle.current
    if (style == UiStyle.LIQUID_GLASS) {
        LiquidSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            valueRange = valueRange,
            enabled = enabled
        )
        return
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        valueRange = valueRange,
        enabled = enabled,
        colors = liquidSliderColors()
    )
}
