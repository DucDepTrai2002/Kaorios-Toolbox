package com.kousei.kaorios.ui.liquid

import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.catalog.components.LiquidSlider as CatalogLiquidSlider

/**
 * Kaorios Liquid Slider — khi có backdrop thì delegate sang
 * [com.kyant.backdrop.catalog.components.LiquidSlider] (thumb refraction + damped drag + inner
 * shadow); fallback về Material3 [Slider] với palette accent.
 */
@Composable
fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true
) {
    val backdrop = LocalLiquidBackdrop.current
    if (backdrop != null && enabled) {
        val span = valueRange.endInclusive - valueRange.start
        // visibilityThreshold = 0.1% span theo catalog SliderContent.
        val threshold = (span * 0.001f).coerceAtLeast(0.0001f)
        CatalogLiquidSlider(
            value = { value },
            onValueChange = onValueChange,
            valueRange = valueRange,
            visibilityThreshold = threshold,
            backdrop = backdrop,
            modifier = modifier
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

@Composable
fun liquidSliderColors(): SliderColors {
    val accent = Color(0xFF0088FF)
    return SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = accent,
        inactiveTrackColor = Color(0x33787878)
    )
}
