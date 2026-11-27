package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.kousei.kaorios.ui.liquid.KaoriosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.system.KsuManagerControl
import com.kousei.kaorios.data.ToolboxSyncTileService
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.glass.GlassCard
import com.kousei.kaorios.ui.haptics.LocalHapticSelectionEnabled
import com.kousei.kaorios.ui.haptics.performKaoriosSelectionHaptic
import androidx.compose.ui.platform.LocalView
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings phong cách grouped list iOS: mỗi nhóm là 1 [GlassCard], bên trong là các row
 * separator mảnh. Tái sử dụng các dialog có sẵn: [OptionDialog], [AvatarDialog],
 * [WallpaperSettingsDialog]. Các tuỳ chọn màu (main_color / text_color) bị ẩn hoàn toàn vì
 * palette đã khoá cứng.
 */
@Composable
fun SettingsGroupedScreen(systemManager: SystemManager, settingsManager: SettingsManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showUiStyleDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showDataSrcDialog by remember { mutableStateOf(false) }
    var showCustomToolboxDataSourceDialog by remember { mutableStateOf(false) }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showHeroImageDialog by remember { mutableStateOf(false) }
    var showHomeAboutDialog by remember { mutableStateOf(false) }
    var showHideLauncherDialog by remember { mutableStateOf(false) }

    val openLink: (String) -> Unit = { url -> openUrl(context, url) }

    if (showHideLauncherDialog) {
        val appPkg = context.packageName
        val adbCmd = "adb shell am start -n $appPkg/com.kousei.kaorios.MainActivity"
        val warningText = stringResource(R.string.setting_hide_launcher_icon_warning) + "\n\n$adbCmd"
        KaoriosDialog(
            onDismissRequest = { showHideLauncherDialog = false },
            title = { Text(stringResource(R.string.setting_hide_launcher_icon)) },
            text = { Text(warningText) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        KaoriosOutlinedButton(onClick = {
                            try {
                                val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                                statusBarManager?.requestAddTileService(
                                    ComponentName(context, ToolboxSyncTileService::class.java),
                                    context.getString(R.string.tile_sync_label),
                                    AndroidIcon.createWithResource(context, R.drawable.ic_app_icon),
                                    context.mainExecutor
                                ) { statusCode ->
                                    if (statusCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                        || statusCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                                    ) {
                                        showHideLauncherDialog = false
                                        settingsManager.saveLauncherIconHidden(true)
                                    }
                                }
                            } catch (_: Throwable) {
                            }
                        }) {
                            Text(stringResource(R.string.btn_add_qs_tile))
                        }
                    }
                    KaoriosTextButton(text = stringResource(R.string.btn_hide_anyway), onClick = {
                        showHideLauncherDialog = false
                        settingsManager.saveLauncherIconHidden(true)
                    })
                }
            },
            dismissButton = {
                KaoriosTextButton(text = stringResource(R.string.cancel), onClick = { showHideLauncherDialog = false })
            }
        )
    }

    if (showUiStyleDialog) {
        OptionDialog(
            title = stringResource(R.string.pref_ui_style_title),
            options = listOf(
                stringResource(R.string.ui_style_floating) to SettingsManager.VALUE_UI_STYLE_FLOATING,
                stringResource(R.string.ui_style_liquid_glass) to SettingsManager.VALUE_UI_STYLE_LIQUID_GLASS
            ),
            onSelect = { settingsManager.saveUiStyle(it) },
            onDismiss = { showUiStyleDialog = false }
        )
    }
    if (showHomeAboutDialog) {
        OptionDialog(
            title = stringResource(R.string.pref_home_about_title),
            options = listOf(
                stringResource(R.string.home_about_oxygen) to SettingsManager.VALUE_HOME_ABOUT_OXYGEN,
                stringResource(R.string.home_about_hyper) to SettingsManager.VALUE_HOME_ABOUT_HYPER_OS
            ),
            onSelect = { settingsManager.saveHomeAboutLayout(it) },
            onDismiss = { showHomeAboutDialog = false }
        )
    }
    if (showThemeDialog) {
        OptionDialog(
            title = stringResource(R.string.theme),
            options = listOf(
                stringResource(R.string.opt_system_dynamic) to "system",
                stringResource(R.string.opt_light) to "light",
                stringResource(R.string.opt_dark) to "dark"
            ),
            onSelect = { settingsManager.saveThemeMode(it) },
            onDismiss = { showThemeDialog = false }
        )
    }
    if (showLangDialog) {
        OptionDialog(
            title = stringResource(R.string.language),
            options = listOf(
                stringResource(R.string.opt_system_dynamic) to "system",
                stringResource(R.string.opt_vi) to "vi",
                stringResource(R.string.opt_en) to "en",
                stringResource(R.string.opt_hi) to "hi",
                stringResource(R.string.opt_in) to "in",
                stringResource(R.string.opt_es) to "es",
                stringResource(R.string.opt_zh) to "zh",
                stringResource(R.string.opt_th) to "th",
                stringResource(R.string.opt_ru) to "ru"
            ),
            onSelect = { settingsManager.saveLanguage(it) },
            onDismiss = { showLangDialog = false }
        )
    }
    if (showDataSrcDialog) {
        OptionDialog(
            title = stringResource(R.string.toolbox_data_source),
            options = listOf(
                stringResource(R.string.opt_toolbox_data_raw) to SettingsManager.VALUE_TOOLBOX_DATA_RAW,
                stringResource(R.string.opt_toolbox_data_custom) to SettingsManager.VALUE_TOOLBOX_DATA_CUSTOM_PREFIX
            ),
            onSelect = {
                if (it == SettingsManager.VALUE_TOOLBOX_DATA_CUSTOM_PREFIX) {
                    showCustomToolboxDataSourceDialog = true
                } else {
                    settingsManager.saveToolboxDataSource(it)
                }
            },
            onDismiss = { showDataSrcDialog = false }
        )
    }
    if (showCustomToolboxDataSourceDialog) {
        CustomToolboxDataSourceDialog(
            settingsManager = settingsManager,
            onDismiss = { showCustomToolboxDataSourceDialog = false }
        )
    }
    if (showAvatarDialog) {
        AvatarDialog(
            context = context,
            settingsManager = settingsManager,
            onDismiss = { showAvatarDialog = false },
            onAvatarUpdated = { settingsManager.notifyAvatarUpdated() }
        )
    }
    if (showWallpaperDialog) {
        WallpaperSettingsDialog(
            settingsManager = settingsManager,
            onDismiss = { showWallpaperDialog = false }
        )
    }
    if (showHeroImageDialog) {
        HeroImageDialog(
            settingsManager = settingsManager,
            onDismiss = { showHeroImageDialog = false },
            onVideoTriggerUpdate = { settingsManager.notifyHeroVideoUpdated() }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        AboutHero()

        SettingsGroup(title = stringResource(R.string.settings_group_appearance)) {
            val uiStyleLabel = when (settingsManager.uiStyle) {
                SettingsManager.VALUE_UI_STYLE_LIQUID_GLASS -> stringResource(R.string.ui_style_liquid_glass)
                else -> stringResource(R.string.ui_style_floating)
            }
            GroupedRow(
                icon = Icons.Default.Animation,
                title = stringResource(R.string.pref_ui_style_title),
                value = uiStyleLabel,
                onClick = { showUiStyleDialog = true }
            )
            if (settingsManager.uiStyle == SettingsManager.VALUE_UI_STYLE_FLOATING) {
                GroupedDivider()
                val aboutLabel = when (settingsManager.homeAboutLayout) {
                    SettingsManager.VALUE_HOME_ABOUT_HYPER_OS -> stringResource(R.string.home_about_hyper)
                    else -> stringResource(R.string.home_about_oxygen)
                }
                GroupedRow(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.pref_home_about_title),
                    value = aboutLabel,
                    onClick = { showHomeAboutDialog = true }
                )
            }
            GroupedDivider()
            val themeLabel = when (settingsManager.themeMode) {
                "light" -> stringResource(R.string.opt_light)
                "dark" -> stringResource(R.string.opt_dark)
                else -> stringResource(R.string.opt_system_dynamic)
            }
            GroupedRow(
                icon = Icons.Default.Brightness6,
                title = stringResource(R.string.theme),
                value = themeLabel,
                onClick = { showThemeDialog = true }
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.AccountCircle,
                title = stringResource(R.string.settings_row_avatar),
                value = stringResource(R.string.custom_avatar_desc),
                onClick = { showAvatarDialog = true }
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.Image,
                title = stringResource(R.string.settings_row_wallpaper),
                value = stringResource(R.string.wallpaper_settings_desc),
                onClick = { showWallpaperDialog = true }
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.Wallpaper,
                title = stringResource(R.string.home_hero_image_title),
                value = stringResource(R.string.home_hero_pick_gallery),
                onClick = { showHeroImageDialog = true }
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_group_data)) {
            val dataSrcLabel = when (settingsManager.toolboxDataSource) {
                SettingsManager.VALUE_TOOLBOX_DATA_RAW -> stringResource(R.string.opt_toolbox_data_raw)
                else -> if (SettingsManager.isCustomToolboxDataSource(settingsManager.toolboxDataSource)) {
                    stringResource(R.string.opt_toolbox_data_custom)
                } else {
                    stringResource(R.string.opt_toolbox_data_raw)
                }
            }
            GroupedRow(
                icon = Icons.Default.Download,
                title = stringResource(R.string.toolbox_data_source),
                value = dataSrcLabel,
                onClick = { showDataSrcDialog = true }
            )
            GroupedDivider()
            val langLabel = when (settingsManager.language) {
                "vi" -> stringResource(R.string.opt_vi)
                "en" -> stringResource(R.string.opt_en)
                "hi" -> stringResource(R.string.opt_hi)
                "in" -> stringResource(R.string.opt_in)
                "es" -> stringResource(R.string.opt_es)
                "zh" -> stringResource(R.string.opt_zh)
                "th" -> stringResource(R.string.opt_th)
                "ru" -> stringResource(R.string.opt_ru)
                else -> stringResource(R.string.opt_system_dynamic)
            }
            GroupedRow(
                icon = Icons.Default.Language,
                title = stringResource(R.string.language),
                value = langLabel,
                onClick = { showLangDialog = true }
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_group_system)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                GroupedRow(
                    icon = Icons.Default.AddCircleOutline,
                    title = stringResource(R.string.setting_add_qs_tile),
                    value = stringResource(R.string.setting_add_qs_tile_desc),
                    onClick = {
                        try {
                            val manager = context.getSystemService(StatusBarManager::class.java)
                                ?: throw IllegalStateException("StatusBarManager unavailable")
                            manager.requestAddTileService(
                                ComponentName(context, ToolboxSyncTileService::class.java),
                                context.getString(R.string.tile_sync_label),
                                AndroidIcon.createWithResource(context, R.drawable.ic_app_icon),
                                context.mainExecutor
                            ) { statusCode ->
                                if (statusCode != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED &&
                                    statusCode != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                    Toast.makeText(context, R.string.tile_sync_subtitle_failed, Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, R.string.tile_sync_subtitle_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                GroupedDivider()
            }
            val toggleFallback: (Boolean) -> Unit = { isChecked ->
                if (isChecked) {
                    scope.launch(Dispatchers.IO) {
                        val hasRoot = systemManager.checkRootAccess()
                        val grantedPm = if (hasRoot) systemManager.grantSelfSettingsPermissionsViaRoot() else false
                        if (hasRoot && grantedPm) {
                            settingsManager.saveFallbackEnabled(true)
                            systemManager.isFallbackEnabled = true
                        } else {
                            settingsManager.saveFallbackEnabled(false)
                            systemManager.isFallbackEnabled = false
                        }
                    }
                } else {
                    settingsManager.saveFallbackEnabled(false)
                    systemManager.isFallbackEnabled = false
                }
            }
            GroupedSwitchRow(
                icon = Icons.Default.VisibilityOff,
                title = stringResource(R.string.setting_hide_launcher_icon),
                description = stringResource(R.string.setting_hide_launcher_icon_desc),
                checked = settingsManager.isLauncherIconHidden,
                onCheckedChange = { enable ->
                    if (enable) {
                        showHideLauncherDialog = true
                    } else {
                        settingsManager.saveLauncherIconHidden(false)
                    }
                }
            )
            GroupedDivider()
            GroupedSwitchRow(
                icon = Icons.Default.Shield,
                title = stringResource(R.string.settings_row_fallback),
                description = stringResource(R.string.fallback_mode_desc),
                checked = settingsManager.isFallbackEnabled,
                onCheckedChange = toggleFallback
            )
            GroupedDivider()
            GroupedSwitchRow(
                icon = Icons.Default.TouchApp,
                title = stringResource(R.string.settings_row_haptic),
                description = null,
                checked = settingsManager.isHapticEnabled,
                onCheckedChange = { settingsManager.saveHapticEnabled(it) }
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_group_about)) {
            val appVersion = remember {
                try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
                } catch (_: Throwable) { "—" }
            }
            val notFound = stringResource(R.string.not_found)
            val fwVer = remember {
                try { KaoriosFramework.getFrameworkVersion() ?: notFound } catch (_: Throwable) { notFound }
            }
            GroupedRow(
                icon = Icons.Default.Build,
                title = stringResource(R.string.app_version, "").trimEnd(':').trimEnd().trimEnd(':'),
                value = appVersion,
                onClick = null
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.BlurOn,
                title = stringResource(R.string.framework_version, "").trimEnd(':').trimEnd().trimEnd(':'),
                value = fwVer,
                onClick = null
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.Code,
                title = "GitHub",
                value = "github.com/hzzmonetvn/Kaorios-Toolbox",
                onClick = {
                    openUrl(context, "https://github.com/hzzmonetvn/Kaorios-Toolbox")
                }
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.Send,
                title = "Telegram",
                value = "t.me/KaoriosToolbox",
                onClick = {
                    openUrl(context, "https://t.me/KaoriosToolbox")
                }
            )
            GroupedDivider()
            GroupedRow(
                icon = Icons.Default.Forum,
                title = stringResource(R.string.tools_section_quotes),
                value = "t.me/KariosToolboxDiscussion",
                onClick = {
                    openUrl(context, "https://t.me/KariosToolboxDiscussion")
                }
            )
        }

        PermissionsCard()
    }
}

@Composable
private fun AboutHero() {
    val context = LocalContext.current
    var tapCount by remember { mutableStateOf(0) }
    var lastTap by remember { mutableStateOf(0L) }
    var showEasterEgg by remember { mutableStateOf(false) }
    var unlockedNow by remember { mutableStateOf(KsuManagerControl.isSecretUnlocked(context)) }
    if (showEasterEgg) {
        KaoriosDialog(
            onDismissRequest = { showEasterEgg = false },
            title = { Text(stringResource(R.string.easter_egg_title)) },
            text = {
                Text(
                    if (unlockedNow) {
                        "Đã mở khóa tính năng ẩn Root Kernel Manager (Module, Superuser, Hide SELinux, Umount Module, ADB Root) trong tab Công cụ."
                    } else {
                        "Đã khóa lại tính năng ẩn Root Kernel Manager."
                    }
                )
            },
            confirmButton = {
                KaoriosTextButton(onClick = { showEasterEgg = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        )
    }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        elevation = 4.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable {
                val now = android.os.SystemClock.elapsedRealtime()
                tapCount = if (now - lastTap <= 1500L) tapCount + 1 else 1
                lastTap = now
                if (tapCount >= 7) {
                    tapCount = 0
                    val next = !KsuManagerControl.isSecretUnlocked(context)
                    KsuManagerControl.setSecretUnlocked(context, next)
                    unlockedNow = next
                    showEasterEgg = true
                }
            }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.kaorios_logo),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = Color.Unspecified
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.author_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        )
        GlassCard(cornerRadius = 22.dp, elevation = 4.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun GroupedRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: (() -> Unit)?
) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    val base = Modifier
        .fillMaxWidth()
        .let { if (onClick != null) it.clickable {
            view.performKaoriosSelectionHaptic(hapticOn)
            onClick()
        } else it }
        .padding(horizontal = 16.dp, vertical = 14.dp)
    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupedSwitchRow(
    icon: ImageVector,
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (description != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        KaoriosSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = {
                view.performKaoriosSelectionHaptic(hapticOn)
                onCheckedChange(it)
            }
        )
    }
}

@Composable
private fun GroupedDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 54.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

private fun openUrl(context: android.content.Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Cannot open link", Toast.LENGTH_SHORT).show()
    }
}
