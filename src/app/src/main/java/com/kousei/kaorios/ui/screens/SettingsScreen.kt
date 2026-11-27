package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.UiStyle

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import com.kousei.kaorios.data.ToolboxSyncTileService
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import android.content.Intent
import android.net.Uri
import java.io.File
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosSlider
import com.kousei.kaorios.ui.components.KaoriosSwitch
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.toastGlobalWriteResult
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.haptics.LocalHapticSelectionEnabled
import com.kousei.kaorios.ui.haptics.performKaoriosSelectionHaptic
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(systemManager: SystemManager, settingsManager: SettingsManager) {
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showToolboxDataSourceDialog by remember { mutableStateOf(false) }
    var showCustomToolboxDataSourceDialog by remember { mutableStateOf(false) }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showHeroImageDialog by remember { mutableStateOf(false) }
    var showUiStyleDialog by remember { mutableStateOf(false) }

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

    if (showAvatarDialog) {
        val context = LocalContext.current
        AvatarDialog(
            context = context,
            settingsManager = settingsManager,
            onDismiss = { showAvatarDialog = false },
            onAvatarUpdated = { settingsManager.notifyAvatarUpdated() }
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
    if (showToolboxDataSourceDialog) {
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
            onDismiss = { showToolboxDataSourceDialog = false }
        )
    }
    if (showCustomToolboxDataSourceDialog) {
        CustomToolboxDataSourceDialog(
            settingsManager = settingsManager,
            onDismiss = { showCustomToolboxDataSourceDialog = false }
        )
    }
    if (showUiStyleDialog) {
        AppearanceSelector(
            selected = settingsManager.uiStyle,
            onSelect = settingsManager::saveUiStyle,
            onDismiss = { showUiStyleDialog = false }
        )
    }

    var showHideLauncherDialog by remember { mutableStateOf(false) }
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
                                statusBarManager.requestAddTileService(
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

    SettingsPage(
        author = { AuthorCard(settingsManager) },
        configuration = {
            SettingsTransferCard(systemManager)
            AppConfigCard(
                systemManager,
                settingsManager,
                onSelectTheme = { showThemeDialog = true },
                onSelectLang = { showLangDialog = true },
                onSelectToolboxDataSource = { showToolboxDataSourceDialog = true },
                onSelectAvatar = { showAvatarDialog = true },
                onSelectWallpaper = { showWallpaperDialog = true },
                onSelectHeroImage = { showHeroImageDialog = true },
                onSelectUiStyle = { showUiStyleDialog = true },
                onShowHideLauncherDialog = { showHideLauncherDialog = true }
            )
        },
        permissions = { PermissionsCard() }
    )
}

@Composable
internal fun SettingsPage(
    author: @Composable () -> Unit,
    configuration: @Composable () -> Unit,
    permissions: @Composable () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(), state = listState,
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { author() }
        item { configuration() }
        item { permissions() }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun OptionDialog(
    title: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    val haptic = rememberKaoriosHapticCallback()
    val closeText = stringResource(R.string.close)
    KaoriosDialog(
        scrollableText = false,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Sử dụng LazyColumn để hỗ trợ cuộn khi danh sách màu dài
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(options) { (label, value) ->
                    KaoriosTextButton(
                        onClick = {
                            view.performKaoriosSelectionHaptic(hapticOn)
                            onSelect(value)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            Text(label, style = KaoriosTheme.typography.bodyLarge, color = KaoriosTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(text = closeText, onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}

@Composable
fun CustomToolboxDataSourceDialog(
    settingsManager: SettingsManager,
    onDismiss: () -> Unit
) {
    var urls by remember(settingsManager.toolboxDataSource, settingsManager.customToolboxDataUrls) {
        mutableStateOf(settingsManager.customToolboxDataUrls)
    }
    val invalidFiles = urls.filter { (_, url) ->
        url.isNotBlank() && !isValidCustomToolboxDataUrl(url)
    }.keys
    val hasCustomUrl = urls.values.any { it.isNotBlank() }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.toolbox_data_source_custom)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.toolbox_data_source_custom_hint))
                SettingsManager.TOOLBOX_DATA_FILES.forEach { fileName ->
                    val url = urls[fileName].orEmpty()
                    KaoriosTextField(
                        value = url,
                        onValueChange = { urls = urls + (fileName to it) },
                        label = { Text(fileName) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = fileName in invalidFiles
                    )
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.save),
                enabled = hasCustomUrl && invalidFiles.isEmpty(),
                onClick = {
                    if (settingsManager.saveCustomToolboxDataSources(urls)) onDismiss()
                }
            )
        },
        dismissButton = {
            KaoriosTextButton(text = stringResource(R.string.cancel), onClick = onDismiss)
        }
    )
}

private fun isValidCustomToolboxDataUrl(value: String): Boolean = runCatching {
    val uri = Uri.parse(value.trim())
    uri.scheme == "https" &&
        !uri.host.isNullOrBlank() &&
        uri.query.isNullOrBlank() &&
        uri.fragment.isNullOrBlank()
}.getOrDefault(false)

@Composable
fun AuthorCard(settingsManager: SettingsManager) {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()
    val appVersion = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unknown"
    } catch (e: PackageManager.NameNotFoundException) {
        "Unknown"
    }

    val openLink = { url: String ->
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) // Bắt buộc khi mở từ Context không phải Activity gốc
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Không thể mở link", Toast.LENGTH_SHORT).show()
        }
    }

    val frameworkVersion = try { KaoriosFramework.getFrameworkVersion() } catch (_: Throwable) { stringResource(R.string.not_found) }
    AuthorCardContent(appVersion, frameworkVersion, openLink)
}

@Composable
internal fun AuthorCardContent(appVersion: String, frameworkVersion: String, openLink: (String) -> Unit) {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()
    KaoriosCard {
        Row(
            modifier = Modifier
                .clickable {
                    haptic()
                    openLink("https://t.me/kousei_vn")
                }
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val logoResId = context.resources.getIdentifier("kousei_logo", "drawable", context.packageName)
            if (logoResId != 0) {
                Icon(
                    painter = painterResource(id = logoResId),
                    contentDescription = null,
                    modifier = Modifier.size(55.dp),
                    tint = Color.Unspecified // Không phủ màu, giữ nguyên màu gốc của logo
                )
            } else {
                Icon(
                    Icons.Default.AccountCircle, null, 
                    modifier = Modifier.size(48.dp),
                    tint = KaoriosTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(R.string.author_name), style = KaoriosTheme.typography.titleLarge, color = KaoriosTheme.colorScheme.primary)
                Text(stringResource(R.string.author_desc), style = KaoriosTheme.typography.bodyMedium, color = KaoriosTheme.colorScheme.onSurfaceVariant)
            }
        }

        KaoriosDivider(modifier = Modifier.padding(horizontal = 16.dp), color = KaoriosTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))

        Column(modifier = Modifier.padding(16.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_version, appVersion),
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = stringResource(R.string.framework_version, frameworkVersion),
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // GitHub
                    val githubResId = context.resources.getIdentifier("github", "drawable", context.packageName)
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            openLink("https://github.com/hzzmonetvn/Kaorios-Toolbox")
                        },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "GitHub" }
                    ) {
                        if (githubResId != 0) {
                            Icon(painterResource(id = githubResId), null, tint = KaoriosTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.Default.Code, null, tint = KaoriosTheme.colorScheme.primary)
                        }
                    }

                    // Telegram Channel
                    val telegramResId = context.resources.getIdentifier("telegram", "drawable", context.packageName)
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            openLink("https://t.me/KaoriosToolbox")
                        },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = context.getString(R.string.telegram_channel) }
                    ) {
                        if (telegramResId != 0) {
                            Icon(painterResource(id = telegramResId), null, tint = KaoriosTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, null, tint = KaoriosTheme.colorScheme.primary)
                        }
                    }

                    // Telegram Discussion (Chat)
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            openLink("https://t.me/KariosToolboxDiscussion")
                        },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = context.getString(R.string.telegram_discussion) }
                    ) {
                        Icon(Icons.Default.Forum, null, tint = KaoriosTheme.colorScheme.primary)
                    }
                }
            }
        }


    }
}

@Composable
fun PermissionsCard() {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()

    fun openManageWriteSettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_msg, e.message ?: ""), Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppDetails() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_msg, e.message ?: ""), Toast.LENGTH_SHORT).show()
        }
    }

    fun openAppPermissionPage() {
        try {
            // Thử mở thẳng trang quản lý quyền (Sử dụng Intent không chính thức nhưng phổ biến)
            context.startActivity(
                Intent("android.settings.APP_PERMISSION_SETTINGS").apply {
                    putExtra("android.intent.extra.PACKAGE_NAME", context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
            try {
                // Nếu lỗi, lùi về trang Thông tin ứng dụng (fallback chuẩn)
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            } catch (e2: Exception) {
                Toast.makeText(context, context.getString(R.string.error_msg, e2.message ?: ""), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val compactBtnPadding = PaddingValues(vertical = 6.dp, horizontal = 12.dp)

    KaoriosCard {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                stringResource(R.string.perm_section_title),
                style = KaoriosTheme.typography.titleSmall,
                color = KaoriosTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.perm_modify_system_settings_title),
                style = KaoriosTheme.typography.labelLarge
            )
            Text(
                stringResource(R.string.perm_modify_system_settings_desc),
                style = KaoriosTheme.typography.labelSmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            KaoriosOutlinedButton(
                onClick = {
                    haptic()
                    openManageWriteSettings()
                },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = compactBtnPadding
            ) {
                Text(
                    stringResource(R.string.perm_open_action),
                    style = KaoriosTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.perm_open_app_details_title),
                style = KaoriosTheme.typography.labelLarge
            )
            Text(
                stringResource(R.string.perm_open_app_details_desc),
                style = KaoriosTheme.typography.labelSmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            KaoriosOutlinedButton(
                onClick = {
                    haptic()
                    openAppDetails()
                },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = compactBtnPadding
            ) {
                Text(
                    stringResource(R.string.perm_open_action),
                    style = KaoriosTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.height(4.dp))
            KaoriosOutlinedButton(
                onClick = {
                    haptic()
                    openAppPermissionPage()
                },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = compactBtnPadding
            ) {
                Text(
                    stringResource(R.string.perm_open_permissions_button),
                    style = KaoriosTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun AppConfigCard(
    systemManager: SystemManager,
    settingsManager: SettingsManager,
    onSelectTheme: () -> Unit,
    onSelectLang: () -> Unit,
    onSelectToolboxDataSource: () -> Unit,
    onSelectAvatar: () -> Unit,
    onSelectWallpaper: () -> Unit,
    onSelectHeroImage: () -> Unit,
    onSelectUiStyle: () -> Unit,
    onShowHideLauncherDialog: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    val scope = rememberCoroutineScope()
    val advancedFeatures = rememberAdvancedFeaturesControl(systemManager)

    val toggleFallback: (Boolean) -> Unit = { isChecked ->
        if (isChecked) {
            scope.launch {
                val (hasRoot, grantedPm, managerPackageSync) = withContext(Dispatchers.IO) {
                    val hasRoot = systemManager.checkRootAccess()
                    val grantedPm = if (hasRoot) systemManager.grantSelfSettingsPermissionsViaRoot() else false
                    systemManager.isFallbackEnabled = hasRoot
                    val syncResult = if (hasRoot) systemManager.syncManagerPackage() else null
                    if (hasRoot) {
                        systemManager.removeLegacyNexAlloySettingsIfNeeded()
                        systemManager.removeLegacyHideToolboxSettingIfNeeded()
                    }
                    Triple(hasRoot, grantedPm, syncResult)
                }
                settingsManager.saveFallbackEnabled(hasRoot)
                if (hasRoot) {
                    Toast.makeText(context, context.getString(R.string.root_granted), Toast.LENGTH_SHORT).show()
                    managerPackageSync?.takeIf { !it.success }?.let {
                        context.toastGlobalWriteResult(it, failMsgRes = R.string.tile_sync_subtitle_failed)
                    }
                    if (grantedPm) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.fallback_root_granted_shell_perms),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(context, context.getString(R.string.root_pm_grant_failed), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, context.getString(R.string.root_denied), Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            settingsManager.saveFallbackEnabled(false)
            systemManager.isFallbackEnabled = false
        }
    }

    AppConfigPresentation(
        state = SettingsUiState(
            uiStyle = settingsManager.uiStyle, themeMode = settingsManager.themeMode,
            language = settingsManager.language, toolboxDataSource = settingsManager.toolboxDataSource,
            fallbackEnabled = settingsManager.isFallbackEnabled, hapticEnabled = settingsManager.isHapticEnabled,
            launcherHidden = settingsManager.isLauncherIconHidden
        ),
        advancedFeatures = advancedFeatures,
        actions = SettingsUiActions(
            onSelectTheme = onSelectTheme,
            onSelectLang = onSelectLang,
            onSelectToolboxDataSource = onSelectToolboxDataSource,
            onSelectAvatar = onSelectAvatar,
            onSelectWallpaper = onSelectWallpaper,
            onSelectHeroImage = onSelectHeroImage,
            onSelectUiStyle = onSelectUiStyle,
            onShowHideLauncherDialog = onShowHideLauncherDialog,
            onFallbackEnabled = toggleFallback,
            onHapticEnabled = settingsManager::saveHapticEnabled,
            onLauncherHidden = settingsManager::saveLauncherIconHidden,
            onAddTile = {
                    try {
                        val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                        statusBarManager.requestAddTileService(
                            ComponentName(context, ToolboxSyncTileService::class.java),
                            context.getString(R.string.tile_sync_label),
                            AndroidIcon.createWithResource(context, R.drawable.ic_app_icon),
                            context.mainExecutor
                        ) {}
                    } catch (_: Throwable) {
                    }
            }
        )
    )
}

@Composable
internal fun AppConfigPresentation(state: SettingsUiState, advancedFeatures: AdvancedFeaturesControl, actions: SettingsUiActions) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    KaoriosSection(stringResource(R.string.settings_group_appearance)) {
        SettingItem(
            Icons.Default.Animation,
            stringResource(R.string.pref_ui_style_title),
            stringResource(when (UiStyle.resolve(state.uiStyle)) {
                UiStyle.LIQUID_GLASS -> R.string.ui_style_liquid_glass
                else -> R.string.ui_style_floating
            }),
            actions.onSelectUiStyle
        )
        SettingItem(
            Icons.Default.Brightness6,
            stringResource(R.string.theme),
            when(state.themeMode) {
                "light" -> stringResource(R.string.opt_light)
                "dark" -> stringResource(R.string.opt_dark)
                else -> stringResource(R.string.opt_system_dynamic)
            },
            actions.onSelectTheme
        )
        SettingItem(
            Icons.Default.AccountCircle,
            stringResource(R.string.custom_avatar),
            stringResource(R.string.custom_avatar_desc),
            actions.onSelectAvatar
        )
        SettingItem(
            Icons.Default.Image,
            stringResource(R.string.wallpaper_settings),
            stringResource(R.string.wallpaper_settings_desc),
            actions.onSelectWallpaper
        )
        SettingItem(
            Icons.Default.Wallpaper,
            stringResource(R.string.home_hero_image_title),
            stringResource(R.string.home_hero_pick_gallery),
            actions.onSelectHeroImage
        )
    }
    Spacer(Modifier.height(20.dp))
    KaoriosSection(stringResource(R.string.settings_group_data)) {
        SettingItem(
            Icons.Default.Language,
            stringResource(R.string.language),
            when(state.language) {
                "vi" -> stringResource(R.string.opt_vi)
                "en" -> stringResource(R.string.opt_en)
                "hi" -> stringResource(R.string.opt_hi)
                "in" -> stringResource(R.string.opt_in)
                "es" -> stringResource(R.string.opt_es)
                "zh" -> stringResource(R.string.opt_zh)
                "th" -> stringResource(R.string.opt_th)
                "ru" -> stringResource(R.string.opt_ru)
                else -> stringResource(R.string.opt_system_dynamic)
            },
            actions.onSelectLang
        )
        SettingItem(
            Icons.Default.Download,
            stringResource(R.string.toolbox_data_source),
            when (state.toolboxDataSource) {
                SettingsManager.VALUE_TOOLBOX_DATA_RAW -> stringResource(R.string.opt_toolbox_data_raw)
                else -> if (SettingsManager.isCustomToolboxDataSource(state.toolboxDataSource)) {
                    stringResource(R.string.opt_toolbox_data_custom)
                } else {
                    stringResource(R.string.opt_toolbox_data_raw)
                }
            },
            actions.onSelectToolboxDataSource
        )
    }
    Spacer(Modifier.height(20.dp))
    KaoriosSection(stringResource(R.string.settings_group_system)) {
        KaoriosListItem(
            modifier = Modifier.clickable {
                view.performKaoriosSelectionHaptic(hapticOn)
                actions.onFallbackEnabled(!state.fallbackEnabled)
            },
            headlineContent = { Text(stringResource(R.string.fallback_mode)) },
            supportingContent = { Text(stringResource(R.string.fallback_mode_desc)) },
            trailingContent = {
                KaoriosSwitch(
                    label = stringResource(R.string.fallback_mode),
                    checked = state.fallbackEnabled,
                    onCheckedChange = {
                        view.performKaoriosSelectionHaptic(hapticOn)
                        actions.onFallbackEnabled(it)
                    }
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
        KaoriosListItem(
            modifier = Modifier.clickable {
                view.performKaoriosSelectionHaptic(hapticOn)
                actions.onHapticEnabled(!state.hapticEnabled)
            },
            headlineContent = { Text(stringResource(R.string.haptic_feedback)) },
            supportingContent = { Text(stringResource(R.string.haptic_feedback_desc)) },
            leadingContent = {
                Icon(Icons.Default.Smartphone, contentDescription = null, tint = KaoriosTheme.colorScheme.primary)
            },
            trailingContent = {
                KaoriosSwitch(
                    label = stringResource(R.string.haptic_feedback),
                    checked = state.hapticEnabled,
                    onCheckedChange = {
                        view.performKaoriosSelectionHaptic(hapticOn)
                        actions.onHapticEnabled(it)
                    }
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            KaoriosListItem(
                modifier = Modifier.clickable {
                    view.performKaoriosSelectionHaptic(hapticOn)
                    actions.onAddTile()
                },
                headlineContent = { Text(stringResource(R.string.setting_add_qs_tile)) },
                supportingContent = { Text(stringResource(R.string.setting_add_qs_tile_desc)) },
                leadingContent = {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = KaoriosTheme.colorScheme.primary)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
        KaoriosListItem(
            modifier = Modifier.clickable {
                view.performKaoriosSelectionHaptic(hapticOn)
                if (!state.launcherHidden) {
                    actions.onShowHideLauncherDialog()
                } else {
                    actions.onLauncherHidden(false)
                }
            },
            headlineContent = { Text(stringResource(R.string.setting_hide_launcher_icon)) },
            supportingContent = { Text(stringResource(R.string.setting_hide_launcher_icon_desc)) },
            leadingContent = {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = KaoriosTheme.colorScheme.primary)
            },
            trailingContent = {
                KaoriosSwitch(
                    label = stringResource(R.string.setting_hide_launcher_icon),
                    checked = state.launcherHidden,
                    onCheckedChange = { enable ->
                        view.performKaoriosSelectionHaptic(hapticOn)
                        if (enable) {
                            actions.onShowHideLauncherDialog()
                        } else {
                            actions.onLauncherHidden(false)
                        }
                    }
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}


@Composable
fun SettingItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, onClick: () -> Unit) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    KaoriosListItem(
        modifier = Modifier.clickable(onClick = {
            view.performKaoriosSelectionHaptic(hapticOn)
            onClick()
        }),
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = KaoriosTheme.colorScheme.primary)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun AvatarDialog(
    context: Context,
    settingsManager: SettingsManager,
    onDismiss: () -> Unit,
    onAvatarUpdated: () -> Unit
) {
    var telegramInput by remember { mutableStateOf("") }
    var isDownloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()

    val titleText = stringResource(R.string.avatar_dialog_title)
    val galleryText = stringResource(R.string.avatar_from_gallery)
    val hintText = stringResource(R.string.telegram_username_hint)
    val telegramBtnText = stringResource(R.string.avatar_from_telegram)
    val downloadingText = stringResource(R.string.downloading)
    val removeText = stringResource(R.string.remove_avatar)
    val cancelText = stringResource(R.string.cancel)
    val errorText = context.getString(R.string.error_downloading)

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val avatarFile = settingsManager.getAvatarFile()
                val tempFile = File(avatarFile.parentFile ?: return@launch, "avatar_import_tmp_${System.currentTimeMillis()}.tmp")
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val fos = java.io.FileOutputStream(tempFile)
                        input.copyTo(fos)
                        fos.flush()
                        fos.fd.sync()
                        fos.close()
                    }
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(tempFile.absolutePath, options)
                    if (options.outWidth > 0 && options.outHeight > 0) {
                        if (!tempFile.renameTo(avatarFile)) {
                            tempFile.inputStream().use { src ->
                                val out = java.io.FileOutputStream(avatarFile)
                                src.copyTo(out)
                                out.flush()
                                out.fd.sync()
                                out.close()
                            }
                            tempFile.delete()
                        }
                        withContext(Dispatchers.Main) {
                            onAvatarUpdated()
                            onDismiss()
                        }
                    } else {
                        tempFile.delete()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (e: Exception) {
                    if (tempFile.exists()) tempFile.delete()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(titleText) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                KaoriosOutlinedButton(
                    onClick = {
                        haptic()
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(galleryText)
                }

                KaoriosTextField(
                    value = telegramInput,
                    onValueChange = { telegramInput = it },
                    label = { Text(hintText) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                KaoriosOutlinedButton(
                    onClick = {
                        haptic()
                        if (telegramInput.isNotBlank()) {
                            isDownloading = true
                            scope.launch(Dispatchers.IO) {
                                val success = downloadAvatarFromNetwork(telegramInput, settingsManager)
                                withContext(Dispatchers.Main) {
                                    isDownloading = false
                                    if (success) {
                                        onAvatarUpdated()
                                        onDismiss()
                                    } else {
                                        Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isDownloading && telegramInput.isNotBlank()
                ) {
                    Text(if (isDownloading) downloadingText else telegramBtnText)
                }

                if (settingsManager.getAvatarFile().exists()) {
                    KaoriosTextButton(
                        onClick = {
                            haptic()
                            settingsManager.getAvatarFile().delete()
                            onAvatarUpdated()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(removeText, color = KaoriosTheme.colorScheme.error)
                    }
                }

                KaoriosDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    thickness = 0.5.dp,
                    color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.avatar_hide_icon_title),
                            style = KaoriosTheme.typography.bodyLarge,
                            color = KaoriosTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.avatar_hide_icon_desc),
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    KaoriosSwitch(
                        label = stringResource(R.string.avatar_hide_icon_title),
                    checked = settingsManager.isAvatarIconHidden,
                        onCheckedChange = {
                            haptic()
                            settingsManager.saveAvatarIconHidden(it)
                        }
                    )
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(text = cancelText, onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}

@Composable
fun WallpaperSettingsDialog(
    settingsManager: SettingsManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val input = context.contentResolver.openInputStream(uri) ?: return@launch
                    input.use {
                        com.kousei.kaorios.data.AtomicDataFile.replace(settingsManager.getWallpaperFile(), it)
                    }
                    withContext(Dispatchers.Main) {
                        settingsManager.notifyWallpaperUpdated()
                        onDismiss()
                    }
                } catch (e: Exception) {
                }
            }
        }
    }

    val title = stringResource(R.string.wallpaper_dialog_title)
    val choose = stringResource(R.string.wallpaper_choose_image)
    val remove = stringResource(R.string.wallpaper_remove_image)
    val cardDimLabel = stringResource(R.string.wallpaper_card_dim)
    val bgDimLabel = stringResource(R.string.wallpaper_background_dim)
    val reset = stringResource(R.string.wallpaper_reset_defaults)
    val close = stringResource(R.string.cancel)

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KaoriosOutlinedButton(
                    onClick = {
                        haptic()
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(choose)
                }
                if (settingsManager.getWallpaperFile().exists()) {
                    KaoriosTextButton(
                        onClick = {
                            haptic()
                            settingsManager.clearWallpaperFile()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(remove, color = KaoriosTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    cardDimLabel,
                    style = KaoriosTheme.typography.labelLarge,
                    color = KaoriosTheme.colorScheme.onSurface
                )
                KaoriosSlider(
                    value = settingsManager.cardDimAmount,
                    onValueChange = { settingsManager.saveCardDimAmount(it) },
                    valueRange = 0f..1f
                )
                Text(
                    "${(settingsManager.cardDimAmount * 100f).toInt()}%",
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    bgDimLabel,
                    style = KaoriosTheme.typography.labelLarge,
                    color = KaoriosTheme.colorScheme.onSurface
                )
                KaoriosSlider(
                    value = settingsManager.wallpaperDimAmount,
                    onValueChange = { settingsManager.saveWallpaperDimAmount(it) },
                    valueRange = 0f..1f
                )
                Text(
                    "${(settingsManager.wallpaperDimAmount * 100f).toInt()}%",
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
                KaoriosTextButton(text = reset,
                    onClick = {
                        haptic()
                        settingsManager.resetAppAppearanceToDefaults()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            KaoriosTextButton(text = close, onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}

private fun normalizeInputToUrl(raw: String): String? {
    var value = raw.trim()
    if (value.isEmpty()) return null
    if (value.startsWith("http://", true) || value.startsWith("https://", true)) {
        return value
    }
    if (value.startsWith("@")) {
        value = value.drop(1)
    }
    if (value.startsWith("t.me/", ignoreCase = true)) {
        value = value.substringAfter("t.me/", missingDelimiterValue = value)
    }
    if (value.isBlank() || value.contains(" ")) return null
    return "https://t.me/$value"
}

private val IMAGE_EXTENSIONS = listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp")
private val OG_IMAGE_REGEX = Regex(
    """<meta[^>]+(?:property|name)\s*=\s*["']og:image["'][^>]*content\s*=\s*["']([^"']+)["'][^>]*>""",
    RegexOption.IGNORE_CASE
)
private val TELEGRAM_IMG_REGEX = Regex(
    """<img[^>]+class\s*=\s*["']tgme_page_photo_image["'][^>]*src\s*=\s*["']([^"']+)["'][^>]*>""",
    RegexOption.IGNORE_CASE
)

private fun looksLikeImage(url: String): Boolean {
    val lower = url.substringBefore('?').lowercase(java.util.Locale.ROOT)
    return IMAGE_EXTENSIONS.any { lower.endsWith(it) }
}

private fun extractImageUrl(document: String): String? {
    val metaMatch = OG_IMAGE_REGEX.find(document)
    if (metaMatch != null) {
        val url = metaMatch.groupValues.getOrNull(1)
        if (!url.isNullOrBlank()) return url
    }
    val imgMatch = TELEGRAM_IMG_REGEX.find(document)
    return imgMatch?.groupValues?.getOrNull(1)
}

private fun downloadAvatarFromNetwork(rawUrl: String, settingsManager: SettingsManager): Boolean {
    val normalizedUrl = normalizeInputToUrl(rawUrl) ?: return false
    val uri = Uri.parse(normalizedUrl)
    val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT)
    if (scheme != "https" && scheme != "http") return false

    var currentUrl = normalizedUrl
    var imageUrl: String? = null

    if (looksLikeImage(currentUrl)) {
        imageUrl = currentUrl
    } else {
        for (redirectCount in 0..5) {
            var profileConn: java.net.HttpURLConnection? = null
            try {
                val profileUrl = java.net.URL(currentUrl)
                profileConn = profileUrl.openConnection() as java.net.HttpURLConnection
                profileConn.instanceFollowRedirects = false
                profileConn.connectTimeout = 10_000
                profileConn.readTimeout = 10_000
                profileConn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                )
                profileConn.connect()

                val responseCode = profileConn.responseCode
                if (responseCode in 300..399) {
                    if (redirectCount == 5) return false
                    val redirect = profileConn.getHeaderField("Location")?.takeIf { it.isNotBlank() } ?: return false
                    val resolvedUrl = java.net.URL(profileUrl, redirect).toString()
                    val redirectScheme = Uri.parse(resolvedUrl).scheme?.lowercase(java.util.Locale.ROOT)
                    if (redirectScheme != "https" && redirectScheme != "http") return false
                    if (scheme == "https" && redirectScheme != "https") return false
                    currentUrl = resolvedUrl
                    if (looksLikeImage(currentUrl)) {
                        imageUrl = currentUrl
                        break
                    }
                } else if (responseCode == java.net.HttpURLConnection.HTTP_OK) {
                    val buffer = CharArray(1024)
                    val sb = java.lang.StringBuilder()
                    profileConn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        var totalChars = 0
                        var charsRead: Int
                        while (reader.read(buffer).also { charsRead = it } != -1) {
                            sb.append(buffer, 0, charsRead)
                            totalChars += charsRead
                            if (totalChars > 512 * 1024) break
                        }
                    }
                    val rawImage = extractImageUrl(sb.toString())
                    if (!rawImage.isNullOrBlank()) {
                        imageUrl = java.net.URL(profileUrl, rawImage).toString()
                    }
                    break
                } else {
                    return false
                }
            } catch (_: Exception) {
                return false
            } finally {
                profileConn?.disconnect()
            }
        }
    }

    if (imageUrl.isNullOrBlank()) return false
    val imageUri = Uri.parse(imageUrl)
    val imageScheme = imageUri.scheme?.lowercase(java.util.Locale.ROOT)
    if (imageScheme != "https" && imageScheme != "http") return false
    if (scheme == "https" && imageScheme != "https") return false

    val avatarFile = settingsManager.getAvatarFile()
    val tempFile = File(avatarFile.parentFile ?: return false, "avatar_download_tmp_${System.currentTimeMillis()}.tmp")

    var imageConn: java.net.HttpURLConnection? = null
    try {
        imageConn = java.net.URL(imageUrl).openConnection() as java.net.HttpURLConnection
        imageConn.connectTimeout = 10_000
        imageConn.readTimeout = 10_000
        imageConn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )
        imageConn.connect()

        if (imageConn.responseCode != java.net.HttpURLConnection.HTTP_OK) {
            return false
        }

        val contentLength = imageConn.contentLengthLong
        if (contentLength > 5 * 1024 * 1024) {
            return false
        }

        var totalBytes = 0L
        val maxBytes = 5 * 1024 * 1024L
        val buffer = ByteArray(8192)
        val input = imageConn.inputStream
        val fos = java.io.FileOutputStream(tempFile)
        try {
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                totalBytes += bytesRead
                if (totalBytes > maxBytes) {
                    return false
                }
                fos.write(buffer, 0, bytesRead)
            }
            fos.flush()
            fos.fd.sync()
        } finally {
            fos.close()
        }

        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(tempFile.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return false
        }

        if (!tempFile.renameTo(avatarFile)) {
            tempFile.inputStream().use { src ->
                val out = java.io.FileOutputStream(avatarFile)
                src.copyTo(out)
                out.flush()
                out.fd.sync()
                out.close()
            }
        }
        return true
    } catch (_: Exception) {
        return false
    } finally {
        imageConn?.disconnect()
        if (tempFile.exists()) {
            tempFile.delete()
        }
    }
}
