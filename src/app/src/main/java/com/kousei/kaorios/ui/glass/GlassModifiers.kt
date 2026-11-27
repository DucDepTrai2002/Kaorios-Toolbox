package com.kousei.kaorios.ui.glass

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Viền 0.5–1dp kiểu "specular highlight" — gradient trắng mờ từ trên xuống để thẻ trông "bóng".
 */
fun Modifier.glassEdgeHighlight(
    shape: Shape,
    strokeWidth: Dp = 0.8.dp,
    dark: Boolean
): Modifier = this.drawWithContent {
    drawContent()
    val highlight = if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.22f),
            0.5f to Color.White.copy(alpha = 0.04f),
            1f to Color.White.copy(alpha = 0.00f)
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.85f),
            0.5f to Color.White.copy(alpha = 0.20f),
            1f to Color.Black.copy(alpha = 0.06f)
        )
    }
    val stroke = Stroke(width = strokeWidth.toPx())
    val cornerPx = when (shape) {
        is RoundedCornerShape -> 28.dp.toPx()
        else -> 0f
    }
    drawRoundRect(
        brush = highlight,
        topLeft = Offset(stroke.width / 2f, stroke.width / 2f),
        size = Size(size.width - stroke.width, size.height - stroke.width),
        cornerRadius = CornerRadius(cornerPx, cornerPx),
        style = stroke
    )
}
