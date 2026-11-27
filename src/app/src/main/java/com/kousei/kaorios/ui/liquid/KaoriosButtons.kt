package com.kousei.kaorios.ui.liquid

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kyant.backdrop.catalog.components.LiquidButton as CatalogLiquidButton

/**
 * Dispatcher cho Material3 [Button]: ở [UiStyle.LIQUID_GLASS] render pill Liquid có tint primary
 * (đọc `DialogContent.accentColor = 0xFF0088FF/0xFF0091FF` của catalog); theme khác dùng
 * [Button] gốc. Signature giữ sát Material để swap đơn giản.
 */
@Composable
fun KaoriosButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val style = LocalUiStyle.current
    val backdrop = LocalLiquidBackdrop.current
    if (style == UiStyle.LIQUID_GLASS && backdrop != null && enabled) {
        CatalogLiquidButton(
            onClick = onClick,
            backdrop = backdrop,
            modifier = modifier,
            tint = accentColor(),
            content = content
        )
        return
    }
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        content = content
    )
}

/**
 * Dispatcher cho [OutlinedButton] — trong Liquid Glass dùng pill Liquid với
 * `surfaceColor = Color.White.copy(0.3)` (giống "Surface Liquid Button" trong
 * `ButtonsContent.kt` catalog).
 */
@Composable
fun KaoriosOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val style = LocalUiStyle.current
    val backdrop = LocalLiquidBackdrop.current
    if (style == UiStyle.LIQUID_GLASS && backdrop != null && enabled) {
        CatalogLiquidButton(
            onClick = onClick,
            backdrop = backdrop,
            modifier = modifier,
            surfaceColor = Color.White.copy(alpha = 0.3f),
            content = content
        )
        return
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        content = content
    )
}

/**
 * Dispatcher cho [TextButton] — trong Liquid Glass dùng "Transparent Liquid Button"
 * (surface/tint đều Unspecified, chỉ có lens refraction + vibrancy).
 */
@Composable
fun KaoriosTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val style = LocalUiStyle.current
    val backdrop = LocalLiquidBackdrop.current
    if (style == UiStyle.LIQUID_GLASS && backdrop != null && enabled) {
        CatalogLiquidButton(
            onClick = onClick,
            backdrop = backdrop,
            modifier = modifier,
            content = content
        )
        return
    }
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
private fun accentColor(): Color {
    val dark = com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme.current
    return if (dark) Color(0xFF0091FF) else Color(0xFF0088FF)
}
