package com.kousei.kaorios.ui.previews

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.ui.components.*
import com.kousei.kaorios.ui.screens.*
import com.kousei.kaorios.ui.theme.*

/** Deterministic shared-component fixture without system, attestation or network calls. */
@Composable
internal fun AppearancePreviewContent(
    style: String, dark: Boolean, page: Int = 0, fontScale: Float = 1f, dialog: Boolean = false
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        KaoriosToolboxTheme(themeMode = if (dark) "dark" else "light", uiStyle = style) {
            val destinations = listOf(
                NavigationDestination(stringResource(R.string.tab_home), Icons.Default.Home),
                NavigationDestination(stringResource(R.string.tab_tools), Icons.Default.Build),
                NavigationDestination(stringResource(R.string.tab_settings), Icons.Default.Settings)
            )
            KaoriosAppLayout(destinations, page, {}, destinations[page].label) {
                when (page) {
                    0 -> LazyColumn(
                        modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item {
                            DeviceHeroCard("Android", stringResource(R.string.app_name), {}, {}, {},
                                background = { Box(Modifier.matchParentSize().background(Color(0xFF1565C0))) },
                                avatar = { Icon(Icons.Default.PhoneAndroid, null, Modifier.size(64.dp), tint = Color.White) })
                        }
                        item {
                            KaoriosCard {
                                Column(Modifier.padding(16.dp)) {
                                    InfoRow(Icons.Default.Android, stringResource(R.string.device_model), "Android")
                                    InfoRow(Icons.Default.Security, stringResource(R.string.security_patch, "2026-09-01"), "Android 17 · API 37")
                                }
                            }
                        }
                    }
                    1 -> ToolsScreen({}, KeyboxStatusState.Error, {})
                    2 -> SettingsPage(
                        author = { AuthorCardContent("2.0.6.2", "2.0.6.2", {}) },
                        configuration = {
                            AppConfigPresentation(
                                SettingsUiState(uiStyle = style, themeMode = if (dark) "dark" else "light"),
                                AdvancedFeaturesControl(
                                    checked = false, enabled = true, descriptionRes = R.string.advanced_features_desc,
                                    onCheckedChange = {}, warning = null, desiredEnabled = false,
                                    canRetry = false, onRetry = {}
                                ),
                                SettingsUiActions()
                            )
                        },
                        permissions = { PermissionsCard() }
                    )
                }
            }
            if (dialog) AppearanceSelector(style, {}, {})
        }
    }
}
