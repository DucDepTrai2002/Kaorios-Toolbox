package com.kousei.kaorios.ui.liquid

import androidx.compose.runtime.compositionLocalOf
import com.kyant.backdrop.backdrops.LayerBackdrop

/**
 * Backdrop chung của toàn ứng dụng ở chế độ [com.kousei.kaorios.ui.theme.UiStyle.LIQUID_GLASS].
 * [com.kousei.kaorios.ui.screens.MainScreen] tạo một layer backdrop cấp gốc bọc nền + pager và
 * đặt vào local này; các component kính (card/button/switch/slider) đọc từ đây để vẽ refraction
 * chuẩn liquid glass của lib Kyant. Null ở các theme khác — component sẽ fallback sang nền
 * đặc / gradient thông thường.
 */
val LocalLiquidBackdrop = compositionLocalOf<LayerBackdrop?> { null }
