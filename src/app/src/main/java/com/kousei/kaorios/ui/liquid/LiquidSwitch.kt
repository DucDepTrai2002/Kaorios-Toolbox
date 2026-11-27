package com.kousei.kaorios.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import com.kyant.backdrop.catalog.components.LiquidToggle as CatalogLiquidToggle

/**
 * Kaorios wrapper cho switch kiểu Liquid Glass. Khi có [LocalLiquidBackdrop] (MainScreen ở
 * Liquid Glass theme) thì delegate sang [com.kyant.backdrop.catalog.components.LiquidToggle]
 * để có đủ damped drag + refraction + inner shadow như demo gốc.
 * Fallback (preview / không có backdrop): vẽ track + thumb gradient đơn giản.
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val backdrop = LocalLiquidBackdrop.current
    if (backdrop != null && enabled) {
        CatalogLiquidToggle(
            selected = { checked },
            onSelect = onCheckedChange,
            backdrop = backdrop,
            modifier = modifier
        )
        return
    }

    // Fallback đơn giản khi không có backdrop (MD3 preview...).
    val dark = LocalIsAppDarkTheme.current
    val accent = if (dark) Color(0xFF30D158) else Color(0xFF34C759)
    val trackOff = if (dark) Color(0xFF787880).copy(0.36f) else Color(0xFF787878).copy(0.2f)
    val trackColor = if (checked) accent else trackOff
    Box(
        modifier = modifier
            .size(64.dp, 28.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
    ) {
        Box(
            modifier = Modifier
                .offset(x = if (checked) 38.dp else 2.dp, y = 2.dp)
                .size(24.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
        )
    }
}
