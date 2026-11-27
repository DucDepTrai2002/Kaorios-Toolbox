package com.kousei.kaorios.ui.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.ui.liquid.LiquidCard
import com.kousei.kaorios.ui.theme.LocalCardDimAmount
import com.kousei.kaorios.ui.theme.LocalGradientCardsEnabled
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kousei.kaorios.ui.theme.appCardContainerColor

/**
 * Thẻ glass/nổi thích ứng theo [LocalUiStyle]:
 *  - [UiStyle.FLOATING]: nền đặc (trắng/đen theo dark), bóng mềm, bo góc 24dp, viền mỏng.
 *  - [UiStyle.GRADIENT]: nền translucent + gradient overlay, viền sáng + edge highlight.
 *  - [UiStyle.LIQUID_GLASS]: dùng Kyant backdrop + LiquidGlass effect (refraction/blur/highlight).
 *  - MD3: nền `surfaceContainerHighest` + viền 0.5dp, bo 12dp (giống `KaoriosCard` cũ).
 *
 * Cấu trúc 2 layer (cho Floating + Gradient): "vỏ card" (shadow/background/border/overlay/highlight)
 * được áp `graphicsLayer { alpha = 1 - cardDim }` → TẤT CẢ layer visual fade đồng bộ khi user kéo
 * slider "Độ mờ thẻ"; content giữ alpha đầy đủ nên chữ/icon luôn đọc được.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    shape: Shape? = null,
    elevation: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalUiStyle.current
    val dark = LocalIsAppDarkTheme.current
    val resolvedShape = shape ?: RoundedCornerShape(cornerRadius)

    when (style) {
        UiStyle.FLOATING -> FloatingCard(modifier, resolvedShape, cornerRadius, elevation, dark, content)
        UiStyle.GRADIENT -> {
            if (LocalGradientCardsEnabled.current) {
                GradientCard(modifier, resolvedShape, cornerRadius, dark, content)
            } else {
                // User tắt gradient cho card: dùng FloatingCard (nền đặc); nền app vẫn gradient.
                FloatingCard(modifier, resolvedShape, cornerRadius, elevation, dark, content)
            }
        }
        UiStyle.LIQUID_GLASS -> LiquidCard(
            modifier = modifier,
            cornerRadius = cornerRadius,
            shape = resolvedShape,
            content = content
        )
        else -> Md3CompatCard(modifier, resolvedShape, content)
    }
}

@Composable
private fun Md3CompatCard(
    modifier: Modifier,
    shape: Shape,
    content: @Composable ColumnScope.() -> Unit
) {
    val dim = LocalCardDimAmount.current
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val alpha = (1f - dim * 0.88f).coerceIn(0.12f, 1f)
    val stableContentColor = MaterialTheme.colorScheme.onSurface
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = base.copy(alpha = alpha)),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        val columnScope = this
        CompositionLocalProvider(LocalContentColor provides stableContentColor) {
            with(columnScope) { content() }
        }
    }
}

/**
 * Floating card — 2 layer:
 *  - Shell (shadow + container + border): fade theo cardDim.
 *  - Content: giữ nguyên alpha.
 */
@Composable
private fun FloatingCard(
    modifier: Modifier,
    shape: Shape,
    cornerRadius: Dp,
    elevation: Dp,
    dark: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val dim = LocalCardDimAmount.current
    val shellAlpha = (1f - dim).coerceIn(0f, 1f)
    val container = appCardContainerColor()
    val borderColor = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Box(modifier = modifier.fillMaxWidth()) {
        // Layer 1: fill (shadow + container) — fade theo cardDim.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = shellAlpha }
                .shadow(
                    elevation = elevation,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.16f)
                )
                .clip(shape)
                .background(container, shape)
        )
        // Layer 2: viền — KHÔNG fade, luôn giữ rõ ranh giới card.
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(BorderStroke(0.6.dp, borderColor), shape)
        )
        // Layer 3: content — alpha đầy đủ, bo góc theo shape để ảnh/nội dung không tràn.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(modifier = Modifier.fillMaxSize().clip(shape)) {
                content()
            }
        }
    }
}

/**
 * Gradient card ([UiStyle.GRADIENT]) — 3 layer:
 *  - Fill (shadow + container + gradient overlay + edge highlight): fade theo cardDim.
 *  - Viền: KHÔNG fade, giữ rõ card dù trong suốt.
 *  - Content: giữ nguyên alpha.
 */
@Composable
private fun GradientCard(
    modifier: Modifier,
    shape: Shape,
    cornerRadius: Dp,
    dark: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val dim = LocalCardDimAmount.current
    val shellAlpha = (1f - dim).coerceIn(0f, 1f)
    val base = appCardContainerColor()
    // Alpha mặc định của card khi không có dim (để nền gradient phía sau vẫn thấm qua một chút).
    val containerAlpha = if (dark) 0.74f else 0.88f
    val container = base.copy(alpha = containerAlpha)
    val borderColor = if (dark) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.65f)

    Box(modifier = modifier.fillMaxWidth()) {
        // Layer 1: fill + overlay + highlight — fade.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { this.alpha = shellAlpha }
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.10f),
                    spotColor = Color.Black.copy(alpha = 0.20f)
                )
                .clip(shape)
                .background(container, shape)
                // Tăng overlay gradient để tông màu nổi rõ lên card.
                .background(cardAccentOverlayBrush(alpha = 0.38f), shape)
                .glassEdgeHighlight(shape, dark = dark)
        )
        // Layer 2: viền — KHÔNG fade.
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(BorderStroke(0.8.dp, borderColor), shape)
        )
        // Layer 3: content — bo góc theo shape để ảnh/nội dung không tràn.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(modifier = Modifier.fillMaxSize().clip(shape)) {
                content()
            }
        }
    }
}
