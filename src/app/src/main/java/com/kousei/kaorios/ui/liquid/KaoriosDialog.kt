package com.kousei.kaorios.ui.liquid

import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle

/**
 * Dispatcher dialog — giữ API Material3 [AlertDialog] (`confirmButton`, `dismissButton`, `title`,
 * `text`) để các call-site chỉ việc đổi tên. Khi ở [UiStyle.LIQUID_GLASS] (và có
 * [LocalLiquidBackdrop]) sẽ render container bằng `drawBackdrop` theo đúng `DialogContent` của
 * AndroidLiquidGlass catalog (`blur(16/8) + lens(24,48,depthEffect) + colorControls`);
 * các theme còn lại dùng `AlertDialog` bản gốc.
 *
 * Lưu ý: các tham số `icon`, `shape`, `containerColor`, `tonalElevation` của Material3
 * **không** được forward cho nhánh Liquid Glass (component tự lo style); truyền vào ở MD3 nhánh
 * Material sẽ được tôn trọng.
 */
@Composable
fun KaoriosDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    val style = LocalUiStyle.current
    if (style == UiStyle.LIQUID_GLASS) {
        LiquidDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            icon = icon,
            title = title,
            text = text,
            dismissButton = dismissButton,
            properties = properties
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        properties = properties
    )
}
