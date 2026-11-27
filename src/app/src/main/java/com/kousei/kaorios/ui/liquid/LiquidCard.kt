package com.kousei.kaorios.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.ui.theme.LocalCardDimAmount
import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.RoundedRectangle

/**
 * Thẻ kính Liquid Glass — dùng [vibrancy] + [blur] nhẹ để card có chất liệu "frosted glass" mà
 * vẫn giữ FPS cao trên nhiều thẻ (10+ cards / LazyColumn / HorizontalPager). Trước đây dùng
 * [com.kyant.backdrop.effects.lens] (RuntimeShader refraction) — trông đẹp nhưng nặng GPU, mỗi
 * frame chạy shader per-pixel cho mọi card visible, gây lag khi swipe pager. `blur` đi qua
 * `RenderEffect.createBlurEffect` hardware-accelerated rẻ hơn nhiều. Blur mạnh hơn + lens vẫn
 * dành cho [LiquidDialog] (1 dialog/màn hình).
 *
 * Container color khớp palette gốc: `0xFFFAFAFA.copy(0.6f)` (light) / `0xFF121212.copy(0.4f)` (dark).
 *
 * Fallback khi không có [LocalLiquidBackdrop]: vẽ nền đặc + shadow giống FloatingCard.
 */
@Composable
fun LiquidCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    shape: Shape? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val backdrop = LocalLiquidBackdrop.current
    val dark = LocalIsAppDarkTheme.current
    val resolvedShape: Shape = shape ?: remember(cornerRadius) { RoundedRectangle(cornerRadius) }
    val containerColor =
        if (dark) Color(0xFF121212).copy(alpha = 0.4f)
        else Color(0xFFFAFAFA).copy(alpha = 0.6f)

    // Stabilize lambdas: mỗi lần LocalCardDimAmount (Float) đổi → LiquidCard recompose. Nếu
    // `effects`/`shape`/`onDrawSurface` là lambda inline, reference đổi mỗi recomposition →
    // DrawBackdropElement.equals() fails → node update() → observeEffects() re-run → blur node
    // invalidate. Làm cho slider "Độ mờ thẻ" rất lag khi 5-8 cards visible đồng thời.
    // `remember` giữ cùng reference → equals pass → không invalidate.
    val density = LocalDensity.current
    val blurRadiusPx = with(density) { 16.dp.toPx() }
    val shapeLambda = remember(resolvedShape) { { resolvedShape } }
    val effectsLambda = remember(blurRadiusPx) {
        val effects: BackdropEffectScope.() -> Unit = {
            vibrancy()
            blur(blurRadiusPx)
        }
        effects
    }
    val onDrawSurfaceLambda = remember(containerColor) {
        val block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
            drawRect(containerColor)
        }
        block
    }
    // Read dim via LocalCardDimAmount.current vẫn gây recomposition của composable — nhưng
    // các lambda trên đã stable nên DrawBackdropElement equals() sẽ pass. Chỉ alpha
    // graphicsLayer thay đổi; đó là re-apply nhẹ, không invalidate drawBackdrop.
    val dim = LocalCardDimAmount.current
    val shellAlpha = (1f - dim).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxWidth()) {
        if (backdrop != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = shellAlpha }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = shapeLambda,
                        effects = effectsLambda,
                        onDrawSurface = onDrawSurfaceLambda
                    )
            )
        } else {
            // Fallback nền đặc + shadow (giống FloatingCard) khi không có backdrop.
            val fallback = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = shellAlpha }
                    .shadow(
                        elevation = 6.dp,
                        shape = resolvedShape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.08f),
                        spotColor = Color.Black.copy(alpha = 0.16f)
                    )
                    .clip(resolvedShape)
                    .background(fallback.copy(alpha = if (dark) 0.85f else 0.95f), resolvedShape)
            )
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(modifier = Modifier.fillMaxSize().clip(resolvedShape)) {
                content()
            }
        }
    }
}
