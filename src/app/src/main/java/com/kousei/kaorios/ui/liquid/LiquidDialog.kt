package com.kousei.kaorios.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.shapes.RoundedRectangle

/**
 * Alert dialog Liquid Glass — config theo
 * `AndroidLiquidGlass-master/catalog/.../destinations/DialogContent.kt`:
 *  - Shape: `RoundedRectangle(48.dp)`.
 *  - Effects: `colorControls(brightness = 0.2 light / 0, saturation = 1.5)` + `blur(16dp light /
 *    8dp dark)` + `lens(24, 48, depthEffect = true)`.
 *  - Highlight: `Plain` để rìa sáng không bị chéo.
 *  - Container color: `0xFFFAFAFA.copy(0.6)` light / `0xFF121212.copy(0.4)` dark.
 *
 * Dùng cho theme [UiStyle.LIQUID_GLASS]; các theme khác hoặc khi thiếu backdrop → fallback
 * Surface đặc của Material3.
 */
@Composable
fun LiquidDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    dismissButton: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    val backdrop = LocalLiquidBackdrop.current
    val dark = LocalIsAppDarkTheme.current
    val style = LocalUiStyle.current
    val containerColor =
        if (dark) Color(0xFF121212).copy(alpha = 0.4f)
        else Color(0xFFFAFAFA).copy(alpha = 0.6f)
    val shape = RoundedRectangle(48.dp)

    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        val base = Modifier.fillMaxWidth().clip(shape)
        val container = if (backdrop != null && style == UiStyle.LIQUID_GLASS) {
            base.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(
                        brightness = if (dark) 0f else 0.2f,
                        saturation = 1.5f
                    )
                    blur(if (dark) 8f.dp.toPx() else 16f.dp.toPx())
                    lens(24f.dp.toPx(), 48f.dp.toPx(), depthEffect = true)
                },
                highlight = { Highlight.Plain },
                onDrawSurface = { drawRect(containerColor) }
            )
        } else {
            base.background(MaterialTheme.colorScheme.surface, shape)
        }
        Box(modifier = modifier.then(container)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                    if (icon != null) {
                        ProvideTextStyle(MaterialTheme.typography.headlineLarge) { icon() }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (title != null) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (text != null) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                        Spacer(Modifier.height(16.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (dismissButton != null) {
                            dismissButton()
                            Spacer(Modifier.width(8.dp))
                        }
                        confirmButton()
                    }
                }
            }
        }
    }
}
