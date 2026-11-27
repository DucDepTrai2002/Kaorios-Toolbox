package com.kousei.kaorios.ui.haptics

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalView

/** Bật rung khi chọn (tab, mục danh sách, v.v.). */
val LocalHapticSelectionEnabled = compositionLocalOf { true }

fun View.performKaoriosSelectionHaptic(prefEnabled: Boolean) {
    if (!prefEnabled) return
    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
}

/** Gọi ở đầu `onClick` / `onCheckedChange` — tôn trọng [LocalHapticSelectionEnabled]. */
@Composable
fun rememberKaoriosHapticCallback(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalHapticSelectionEnabled.current
    return remember(view, enabled) {
        { view.performKaoriosSelectionHaptic(enabled) }
    }
}
