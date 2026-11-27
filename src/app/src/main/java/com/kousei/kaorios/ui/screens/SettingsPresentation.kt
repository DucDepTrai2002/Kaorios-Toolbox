package com.kousei.kaorios.ui.screens

import androidx.compose.runtime.Immutable
import com.kousei.kaorios.ui.theme.UiStyle

@Immutable
internal data class SettingsUiState(
    val uiStyle: String = UiStyle.FLOATING,
    val themeMode: String = "system",
    val language: String = "system",
    val toolboxDataSource: String = "raw",
    val fallbackEnabled: Boolean = false,
    val hapticEnabled: Boolean = true,
    val launcherHidden: Boolean = false
)

internal data class SettingsUiActions(
    val onSelectTheme: () -> Unit = {},
    val onSelectLang: () -> Unit = {},
    val onSelectToolboxDataSource: () -> Unit = {},
    val onSelectAvatar: () -> Unit = {},
    val onSelectWallpaper: () -> Unit = {},
    val onSelectHeroImage: () -> Unit = {},
    val onSelectUiStyle: () -> Unit = {},
    val onShowHideLauncherDialog: () -> Unit = {},
    val onFallbackEnabled: (Boolean) -> Unit = {},
    val onHapticEnabled: (Boolean) -> Unit = {},
    val onLauncherHidden: (Boolean) -> Unit = {},
    val onAddTile: () -> Unit = {}
)
