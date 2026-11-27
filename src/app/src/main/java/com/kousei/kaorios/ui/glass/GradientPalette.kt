package com.kousei.kaorios.ui.glass

import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Một thang trung tính duy nhất cho mọi bề mặt: nền, dải tiêu đề card, overlay.
 *
 * Trước đây mỗi bề mặt mang một cặp màu riêng (lam → tím → hồng). Giờ chỉ còn graphite hơi lạnh,
 * chênh lệch giữa các stop là một bậc sáng, không đổi hue — màu sắc chỉ còn ở nội dung.
 */
object GradientPalette {
    val LightStops: List<Color> = listOf(
        Color(0xFFF7F8FA),
        Color(0xFFF1F2F5),
        Color(0xFFEAECF0),
        Color(0xFFE3E6EB)
    )

    val DarkStops: List<Color> = listOf(
        Color(0xFF0B0B0D),
        Color(0xFF111114),
        Color(0xFF16161A),
        Color(0xFF1B1B20)
    )
}


@Composable
fun rememberGradientStops(): List<Color> {
    return if (LocalIsAppDarkTheme.current) GradientPalette.DarkStops else GradientPalette.LightStops
}

/** Gradient xéo từ trên-trái xuống dưới-phải — dùng cho background app. */
@Composable
fun appGradientBrush(alpha: Float = 1f): Brush {
    val stops = rememberGradientStops()
    return Brush.linearGradient(
        colors = stops.map { it.copy(alpha = (it.alpha * alpha).coerceIn(0f, 1f)) },
        start = Offset.Zero,
        end = Offset(1000f, 1800f)
    )
}

/** Dải mảnh trên cùng của Software info card — cùng thang, chỉ nhấn nhẹ hơn nền. */
@Composable
fun softwareHeaderGradientBrush(alpha: Float = 0.55f): Brush {
    val dark = LocalIsAppDarkTheme.current
    val colors = if (dark) {
        listOf(
            Color(0xFF26262C).copy(alpha = alpha),
            Color(0xFF1F1F24).copy(alpha = alpha * 0.85f),
            Color.Transparent
        )
    } else {
        listOf(
            Color(0xFFDDE1E8).copy(alpha = alpha),
            Color(0xFFE7EAEF).copy(alpha = alpha * 0.85f),
            Color.Transparent
        )
    }
    return Brush.linearGradient(colors = colors)
}

/** Overlay nhẹ đắp lên card; giữ trung tính để card vẫn đọc được. */
@Composable
fun cardAccentOverlayBrush(alpha: Float = 0.18f): Brush {
    val dark = LocalIsAppDarkTheme.current
    val colors = if (dark) {
        listOf(
            Color(0xFF2A2A31).copy(alpha = alpha),
            Color(0xFF232329).copy(alpha = alpha * 0.90f),
            Color.Transparent
        )
    } else {
        listOf(
            Color(0xFFE8EBF0).copy(alpha = alpha),
            Color(0xFFF0F2F6).copy(alpha = alpha * 0.90f),
            Color.Transparent
        )
    }
    return Brush.linearGradient(
        colors = colors,
        start = Offset.Zero,
        end = Offset(700f, 1100f)
    )
}
