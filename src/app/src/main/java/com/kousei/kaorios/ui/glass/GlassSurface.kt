package com.kousei.kaorios.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.kousei.kaorios.ui.theme.LocalAppWallpaperActive
import com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle

/**
 * Container nền cho Home/Tools/Settings ở chế độ Floating / Gradient / Liquid Glass:
 * - [UiStyle.FLOATING]: màu xám nhẹ theo ColorScheme (không gradient).
 * - [UiStyle.GRADIENT]: phủ gradient nhiều màu toàn màn hình.
 * - [UiStyle.LIQUID_GLASS]: nền sáng/tối trơn (không gradient) để Kyant backdrop
 *   render refraction rõ hơn; lớp backdrop được gắn ở cấp MainScreen.
 * - [UiStyle.MD3]: không vẽ gì (để Scaffold cũ xử lý).
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val style = LocalUiStyle.current
    val dark = LocalIsAppDarkTheme.current
    val hasWallpaper = LocalAppWallpaperActive.current
    val background = MaterialTheme.colorScheme.background
    // Nếu có wallpaper hoặc ở Liquid Glass (nền đã vẽ ở MainScreen trong layerBackdrop) → để
    // trong suốt. Các theme còn lại phủ màu theme để tiết kiệm overdraw với nền fullscreen.
    val rootModifier = if (hasWallpaper || style == UiStyle.LIQUID_GLASS) {
        modifier.fillMaxSize()
    } else {
        modifier.fillMaxSize().background(background)
    }
    Box(modifier = rootModifier) {
        when (style) {
            UiStyle.GRADIENT -> {
                if (!hasWallpaper) {
                    Box(modifier = Modifier.fillMaxSize().background(appGradientBrush()))
                }
                // Veil: nếu có wallpaper thì mờ nhẹ để ảnh vẫn thấy rõ; không thì dày hơn để "kính mờ".
                val veil = if (hasWallpaper) {
                    if (dark) Color.Black.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.14f)
                } else {
                    if (dark) Color.Black.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.32f)
                }
                Box(modifier = Modifier.fillMaxSize().background(veil))
            }
            UiStyle.LIQUID_GLASS -> {
                // Liquid Glass: nền + gradient được vẽ ở cấp MainScreen **bên trong**
                // layerBackdrop(cardBackdrop) để card refract. GlassSurface không vẽ thêm ở đây,
                // tránh bị capture thêm một lần và tránh đệ quy backdrop.
            }
            UiStyle.FLOATING -> {
                if (!hasWallpaper) {
                    val ambient = if (dark) {
                        Brush.verticalGradient(
                            0f to Color(0xFF1A1A1C).copy(alpha = 0.35f),
                            0.5f to Color.Transparent,
                            1f to Color(0xFF000000).copy(alpha = 0.25f)
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.65f),
                            0.5f to Color.Transparent,
                            1f to Color(0xFFE5E5EA).copy(alpha = 0.35f)
                        )
                    }
                    Box(modifier = Modifier.fillMaxSize().background(ambient))
                }
            }
            else -> { /* MD3: không vẽ overlay */ }
        }
        content()
    }
}
