package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosSwitch
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.data.FrameworkSettingsHelper
import com.kousei.kaorios.data.TrickyPackageMode
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.toastGlobalWriteResult
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FeatureForceStopKind {
    NONE,
    GMS_AND_VENDING,
    PACKAGE_PHOTOS,
}

private enum class FeatureSettingsTable {
    GLOBAL,
    SYSTEM,
    SECURE,
}

private data class FrameworkBoolRow(
    @param:StringRes val titleRes: Int,
    val key: String,
    @param:StringRes val descRes: Int,
    val defaultWhenUnset: Boolean,
    val infoKind: FeatureInfoKind,
    val forceStopKind: FeatureForceStopKind,
    val settingsTable: FeatureSettingsTable = FeatureSettingsTable.GLOBAL,
    /** UI "disable" toggle ON when underlying setting is 0; defaultWhenUnset is the setting default (1 = on). */
    val invertedSetting: Boolean = false,
)

private fun attestationPifToggleRows(): List<FrameworkBoolRow> = listOf(
    FrameworkBoolRow(
        titleRes = R.string.fw_fakegapps_spoof,
        key = KaoriosFramework.KAORIOS_FAKEGAPPS_SPOOF,
        descRes = R.string.fw_fakegapps_spoof_desc,
        defaultWhenUnset = false,
        infoKind = FeatureInfoKind.PIF_GMS,
        forceStopKind = FeatureForceStopKind.GMS_AND_VENDING,
        settingsTable = FeatureSettingsTable.GLOBAL,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_spoof_gms,
        key = KaoriosFramework.KAORIOS_SPOOF_GMS,
        descRes = R.string.fw_spoof_gms_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.PIF_GMS,
        forceStopKind = FeatureForceStopKind.GMS_AND_VENDING,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_spoof_vending,
        key = KaoriosFramework.KAORIOS_SPOOF_VENDING,
        descRes = R.string.fw_spoof_vending_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.PIF_VENDING,
        forceStopKind = FeatureForceStopKind.GMS_AND_VENDING,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_keybox_enabled,
        key = KaoriosFramework.KAORIOS_KEYBOX_ENABLED,
        descRes = R.string.fw_keybox_enabled_desc,
        defaultWhenUnset = false,
        infoKind = FeatureInfoKind.KEYBOX_ENABLED,
        forceStopKind = FeatureForceStopKind.NONE,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_keybox_apply_all,
        key = KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL,
        descRes = R.string.fw_keybox_apply_all_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.KEYBOX_APPLY_ALL,
        forceStopKind = FeatureForceStopKind.NONE,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_always_strong,
        key = KaoriosFramework.KAORIOS_ALWAYS_STRONG,
        descRes = R.string.fw_always_strong_desc,
        defaultWhenUnset = false,
        infoKind = FeatureInfoKind.KEYBOX_ENABLED,
        forceStopKind = FeatureForceStopKind.NONE,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_pif_spoof_photos,
        key = KaoriosFramework.KAORIOS_SPOOF_PHOTOS,
        descRes = R.string.fw_pif_spoof_photos_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.PHOTOS,
        forceStopKind = FeatureForceStopKind.PACKAGE_PHOTOS,
    ),
    FrameworkBoolRow(
        titleRes = R.string.fw_gameprops_enabled,
        key = KaoriosFramework.KAORIOS_SPOOF_GAMEPROPS,
        descRes = R.string.fw_attest_gameprops_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.GAME_JSON_PACKAGES,
        forceStopKind = FeatureForceStopKind.NONE,
    ),
)

private fun secureSettingsToggleRows(): List<FrameworkBoolRow> = listOf(
    FrameworkBoolRow(
        titleRes = R.string.fw_hide_rotation_suggestions,
        key = KaoriosFramework.SHOW_ROTATION_SUGGESTIONS,
        descRes = R.string.fw_hide_rotation_suggestions_desc,
        defaultWhenUnset = true,
        infoKind = FeatureInfoKind.ROTATION_SUGGESTIONS,
        forceStopKind = FeatureForceStopKind.NONE,
        settingsTable = FeatureSettingsTable.SECURE,
        invertedSetting = true,
    ),
)

private fun systemSettingsToggleRows(): List<FrameworkBoolRow> = listOf(
    FrameworkBoolRow(
        titleRes = R.string.fw_show_touches,
        key = KaoriosFramework.SHOW_TOUCHES,
        descRes = R.string.fw_show_touches_desc,
        defaultWhenUnset = false,
        infoKind = FeatureInfoKind.SHOW_TOUCHES,
        forceStopKind = FeatureForceStopKind.NONE,
        settingsTable = FeatureSettingsTable.SYSTEM,
    ),
)

private fun deviceSettingsToggleRows(): List<FrameworkBoolRow> =
    secureSettingsToggleRows() + systemSettingsToggleRows()

private fun allFeatureToggleRows(): List<FrameworkBoolRow> =
    attestationPifToggleRows() + deviceSettingsToggleRows()

private fun readSettingRaw(systemManager: SystemManager, row: FrameworkBoolRow): String? =
    when (row.settingsTable) {
        FeatureSettingsTable.GLOBAL -> systemManager.getGlobalString(row.key, null)
        FeatureSettingsTable.SYSTEM -> systemManager.getSystemString(row.key, null)
        FeatureSettingsTable.SECURE -> systemManager.getSecureString(row.key, null)
    }

private fun writeSettingRaw(
    systemManager: SystemManager,
    row: FrameworkBoolRow,
    value: String,
): GlobalWriteResult = when (row.settingsTable) {
    FeatureSettingsTable.GLOBAL -> systemManager.putGlobalString(row.key, value)
    FeatureSettingsTable.SYSTEM -> systemManager.putSystemString(row.key, value)
    FeatureSettingsTable.SECURE -> systemManager.putSecureString(row.key, value)
}

private fun allGlobalSnapshotKeys(): Set<String> = buildSet {
    add(KaoriosFramework.KAORIOS_TIME)
    allFeatureToggleRows()
        .filter { it.settingsTable == FeatureSettingsTable.GLOBAL }
        .forEach { add(it.key) }
    add(KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE)
    add(KaoriosFramework.KAORIOS_SECURE_FLAG)
}

/** AOSP: Settings#ACTION_AUTOFILL_SETTINGS (API 26+) */
private const val ACTION_AUTOFILL_SETTINGS = "android.settings.AUTOFILL_SETTINGS"

private fun hiddenSettingsEntries(): List<Pair<Int, Intent>> = buildList {
    add(R.string.fw_hidden_setting_developer to Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    add(R.string.fw_hidden_setting_apps to Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS))
    add(R.string.fw_hidden_setting_default_apps to Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    add(R.string.fw_hidden_setting_autofill to Intent(ACTION_AUTOFILL_SETTINGS))
    add(R.string.fw_hidden_setting_accessibility to Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    add(R.string.fw_hidden_setting_keyboard to Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    add(R.string.fw_hidden_setting_display to Intent(Settings.ACTION_DISPLAY_SETTINGS))
    add(R.string.fw_hidden_setting_security to Intent(Settings.ACTION_SECURITY_SETTINGS))
    add(R.string.fw_hidden_setting_privacy to Intent(Settings.ACTION_PRIVACY_SETTINGS))
    add(R.string.fw_hidden_setting_location to Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    add(R.string.fw_hidden_setting_notification_access to Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    add(R.string.fw_hidden_setting_battery to Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    add(R.string.fw_hidden_setting_storage to Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
    add(R.string.fw_hidden_setting_sound to Intent(Settings.ACTION_SOUND_SETTINGS))
    add(R.string.fw_hidden_setting_language to Intent(Settings.ACTION_LOCALE_SETTINGS))
    add(R.string.fw_hidden_setting_date_time to Intent(Settings.ACTION_DATE_SETTINGS))
    add(R.string.fw_hidden_setting_wifi to Intent(Settings.ACTION_WIFI_SETTINGS))
    add(R.string.fw_hidden_setting_bluetooth to Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    add(R.string.fw_hidden_setting_nfc to Intent(Settings.ACTION_NFC_SETTINGS))
    add(R.string.fw_hidden_setting_vpn to Intent(Settings.ACTION_VPN_SETTINGS))
}

private fun Context.launchSystemSettingsIntent(intent: Intent) {
    val i = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        if (packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            startActivity(i)
        } else {
            Toast.makeText(this, R.string.fw_hidden_setting_open_failed, Toast.LENGTH_SHORT).show()
        }
    } catch (_: Exception) {
        Toast.makeText(this, R.string.fw_hidden_setting_open_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun runForceStopAfterToggle(systemManager: SystemManager, kind: FeatureForceStopKind) {
    when (kind) {
        FeatureForceStopKind.NONE -> Unit
        FeatureForceStopKind.GMS_AND_VENDING ->
            systemManager.forceStopPlayStoresAfterIntegrityChange()
        FeatureForceStopKind.PACKAGE_PHOTOS ->
            systemManager.forceStopApp("com.google.android.apps.photos")
    }
}

/**
 * Công tắc Attestation / PIF — đồng bộ qua framework; PIF, keybox, game JSON sửa ở tab khác.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeaturesToolScreen(
    systemManager: SystemManager,
    fallbackEnabled: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()
    var globalSnapshot by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    val attestationRows = remember {
        attestationPifToggleRows().filterNot { it.key in setOf(
            KaoriosFramework.KAORIOS_SPOOF_GMS,
            KaoriosFramework.KAORIOS_SPOOF_VENDING,
            KaoriosFramework.KAORIOS_ALWAYS_STRONG
        ) }
    }
    val deviceSettingsRows = remember { deviceSettingsToggleRows() }
    val allToggleRows = remember { allFeatureToggleRows() }
    var infoDialogRow by remember { mutableStateOf<FrameworkBoolRow?>(null) }
    var infoDialogBody by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showHiddenSettingsDialog by remember { mutableStateOf(false) }
    var showRootPropsDialog by remember { mutableStateOf(false) }
    var hasRootAccess by remember { mutableStateOf(false) }
    var secureFlagWorking by remember { mutableStateOf<Boolean?>(null) }
    val hiddenSettingsItems = remember { hiddenSettingsEntries() }

    LaunchedEffect(systemManager) {
        hasRootAccess = withContext(Dispatchers.IO) { systemManager.checkRootAccess() }
    }

    fun reloadFromSettings() {
        scope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                buildMap {
                    allGlobalSnapshotKeys().forEach { key ->
                        put(key, systemManager.getGlobalString(key, null))
                    }
                    deviceSettingsToggleRows()
                        .filter { it.settingsTable != FeatureSettingsTable.GLOBAL }
                        .forEach { row ->
                            put(row.key, readSettingRaw(systemManager, row))
                        }
                }
            }
            globalSnapshot = snapshot
        }
    }

    fun persistBoolRow(row: FrameworkBoolRow, value: Boolean) {
        val settingOn = if (row.invertedSetting) !value else value
        val newRaw = FrameworkSettingsHelper.boolToSetting(settingOn)
        val previous = globalSnapshot[row.key]
        globalSnapshot = globalSnapshot + (row.key to newRaw)
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                var previousPhotosConfig: String? = null
                val photosConfigResult = if (row.key == KaoriosFramework.KAORIOS_SPOOF_PHOTOS) {
                    try {
                        val raw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, "") ?: ""
                        previousPhotosConfig = raw
                        val configured = FrameworkSettingsHelper.configurePhotosSpoof(raw, settingOn)
                        systemManager.putGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, configured)
                    } catch (_: Exception) {
                        GlobalWriteResult(success = false, suggestFallback = false)
                    }
                } else null
                if (photosConfigResult != null && !photosConfigResult.valueWritten) {
                    return@withContext photosConfigResult
                }
                val settingResult = writeSettingRaw(systemManager, row, newRaw)
                if (!settingResult.valueWritten) {
                    previousPhotosConfig?.let { raw ->
                        systemManager.putGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, raw)
                    }
                }
                val rPut = photosConfigResult?.combinedWith(settingResult) ?: settingResult
                if (rPut.valueWritten) {
                    runForceStopAfterToggle(systemManager, row.forceStopKind)
                }
                rPut
            }
            if (!res.valueWritten) {
                globalSnapshot = globalSnapshot + (row.key to previous)
                context.toastGlobalWriteResult(res)
            } else {
                if (res.isPartial) {
                    context.toastGlobalWriteResult(res)
                }
                if (row.settingsTable == FeatureSettingsTable.GLOBAL) {
                    val time = withContext(Dispatchers.IO) {
                        systemManager.getGlobalString(KaoriosFramework.KAORIOS_TIME, null)
                    }
                    globalSnapshot = globalSnapshot + (KaoriosFramework.KAORIOS_TIME to time)
                }
            }
        }
    }

    fun persistKeyboxDisabledSideEffects() {
        val keyboxRow = attestationRows.first { it.key == KaoriosFramework.KAORIOS_KEYBOX_ENABLED }
        val applyAllRow = attestationRows.first { it.key == KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL }
        val prevK = globalSnapshot[keyboxRow.key]
        val prevA = globalSnapshot[applyAllRow.key]
        globalSnapshot = globalSnapshot + (keyboxRow.key to "0") + (applyAllRow.key to "0")
        scope.launch {
            val (r1, r2) = withContext(Dispatchers.IO) {
                val r1 = systemManager.putGlobalString(keyboxRow.key, "0")
                if (!r1.valueWritten) {
                    return@withContext r1 to null
                }
                val r2 = systemManager.putGlobalString(applyAllRow.key, "0")
                runForceStopAfterToggle(systemManager, keyboxRow.forceStopKind)
                if (!r2.valueWritten) {
                    return@withContext r1 to r2
                }
                r1 to r2
            }
            if (!r1.valueWritten) {
                globalSnapshot = globalSnapshot + (keyboxRow.key to prevK) + (applyAllRow.key to prevA)
                context.toastGlobalWriteResult(r1)
            } else if (r2 != null && !r2.valueWritten) {
                globalSnapshot = globalSnapshot + (applyAllRow.key to prevA)
                context.toastGlobalWriteResult(r2, failMsgRes = R.string.fw_apply_transaction_partial)
                if (r1.isPartial) context.toastGlobalWriteResult(r1)
                reloadFromSettings()
            } else {
                if (r1.isPartial) context.toastGlobalWriteResult(r1)
                else if (r2 != null && r2.isPartial) context.toastGlobalWriteResult(r2)
                val time = withContext(Dispatchers.IO) {
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_TIME, null)
                }
                globalSnapshot = globalSnapshot + (KaoriosFramework.KAORIOS_TIME to time)
            }
        }
    }

    fun persistApplyAllMode(mode: TrickyPackageMode) {
        val key = KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE
        val newRaw = FrameworkSettingsHelper.applyAllModeEnumToRaw(mode)
        val previous = globalSnapshot[key]
        globalSnapshot = globalSnapshot + (key to newRaw)
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                systemManager.putGlobalString(key, newRaw)
            }
            if (!res.valueWritten) {
                globalSnapshot = globalSnapshot + (key to previous)
                context.toastGlobalWriteResult(res)
            } else {
                if (res.isPartial) {
                    context.toastGlobalWriteResult(res)
                }
                val time = withContext(Dispatchers.IO) {
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_TIME, null)
                }
                globalSnapshot = globalSnapshot + (KaoriosFramework.KAORIOS_TIME to time)
            }
        }
    }

    fun persistSecureFlag(value: Boolean) {
        val key = KaoriosFramework.KAORIOS_SECURE_FLAG
        val newRaw = FrameworkSettingsHelper.boolToSetting(value)
        val previous = globalSnapshot[key]
        globalSnapshot = globalSnapshot + (key to newRaw)
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                systemManager.putGlobalString(key, newRaw)
            }
            if (!res.valueWritten) {
                globalSnapshot = globalSnapshot + (key to previous)
                context.toastGlobalWriteResult(res)
            } else {
                if (res.isPartial) {
                    context.toastGlobalWriteResult(res)
                }
                val time = withContext(Dispatchers.IO) {
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_TIME, null)
                }
                globalSnapshot = globalSnapshot + (KaoriosFramework.KAORIOS_TIME to time)
            }
        }
    }

    LaunchedEffect(fallbackEnabled) {
        val (initWarnings, isSecureWorking) = withContext(Dispatchers.IO) {
            val warnings = mutableListOf<GlobalWriteResult>()
            for (row in allToggleRows) {
                val v = readSettingRaw(systemManager, row)
                if (FrameworkSettingsHelper.needsKaoriosBoolDefault(v)) {
                    val raw = FrameworkSettingsHelper.boolToSetting(row.defaultWhenUnset)
                    val result = writeSettingRaw(systemManager, row, raw)
                    if (!result.success) warnings += result
                }
            }
            // Auto-init KAORIOS_KEYBOX_APPLY_ALL_MODE with default "gen" when Settings Global is null
            // Note: SystemManager.putGlobalString already bumps epoch internally via KaoriosFramework
            val applyAllModeRaw = systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE, null)
            if (applyAllModeRaw == null) {
                val result = systemManager.putGlobalString(KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE, "gen")
                if (!result.success) warnings += result
            }
            // Read secure flag working gate
            val secureWorking = systemManager.getGlobalString(KaoriosFramework.KAORIOS_SECURE_FLAG_WORK, null) == "1"
            Pair(warnings, secureWorking)
        }
        secureFlagWorking = isSecureWorking
        initWarnings.firstOrNull { !it.valueWritten }?.let { context.toastGlobalWriteResult(it) }
        initWarnings.firstOrNull { it.isPartial }?.let { context.toastGlobalWriteResult(it) }
        reloadFromSettings()
    }

    LaunchedEffect(infoDialogRow) {
        val row = infoDialogRow
        if (row == null) {
            infoDialogBody = ""
            return@LaunchedEffect
        }
        infoDialogBody = withContext(Dispatchers.IO) {
            buildFeatureToggleInfoText(context, systemManager, row.infoKind)
        }
    }

    if (infoDialogRow != null) {
        val row = infoDialogRow!!
        KaoriosDialog(
            onDismissRequest = {
                infoDialogRow = null
                infoDialogBody = ""
            },
            title = {
                Text(
                    stringResource(row.titleRes),
                    maxLines = 1
                )
            },
            text = {
                Text(
                    text = infoDialogBody,
                    modifier = Modifier,
                    style = KaoriosTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                KaoriosTextButton(text = stringResource(R.string.close), onClick = {
                    haptic()
                    infoDialogRow = null
                    infoDialogBody = ""
                })
            }
        )
    }

    if (showHiddenSettingsDialog) {
        KaoriosDialog(
        scrollableText = false,
            onDismissRequest = { showHiddenSettingsDialog = false },
            title = { Text(stringResource(R.string.fw_hidden_settings_dialog_title)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(hiddenSettingsItems, key = { it.first }) { (titleRes, intent) ->
                        KaoriosTextButton(
                            onClick = {
                                haptic()
                                context.launchSystemSettingsIntent(intent)
                                showHiddenSettingsDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(titleRes),
                                style = KaoriosTheme.typography.bodyLarge,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                KaoriosTextButton(text = stringResource(R.string.close), onClick = {
                    haptic()
                    showHiddenSettingsDialog = false
                })
            }
        )
    }

    if (showRootPropsDialog) {
        RootPropsDialog(
            systemManager = systemManager,
            onDismiss = {
                haptic()
                showRootPropsDialog = false
            }
        )
    }

    if (showResetConfirm) {
        KaoriosDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.fw_features_reset_title)) },
            text = { Text(stringResource(R.string.fw_features_reset_message)) },
            confirmButton = {
                KaoriosTextButton(text = stringResource(R.string.fw_features_reset_confirm),
                    onClick = {
                        haptic()
                        showResetConfirm = false
                        scope.launch {
                            // Reset rows are independent writes; always reload their persisted values.
                            val results = withContext(Dispatchers.IO) {
                                allToggleRows.map { row ->
                                    writeSettingRaw(
                                        systemManager, row,
                                        FrameworkSettingsHelper.boolToSetting(row.defaultWhenUnset)
                                    )
                                } + systemManager.putGlobalString(
                                    KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE, "gen"
                                )
                            }
                            reloadFromSettings()
                            val failed = results.firstOrNull { !it.valueWritten }
                            if (failed != null) {
                                context.toastGlobalWriteResult(
                                    failed.copy(suggestFallback = results.any { it.suggestFallback }),
                                    failMsgRes = if (results.any { it.valueWritten })
                                        R.string.fw_apply_transaction_partial else R.string.fw_apply_fail
                                )
                            }
                            results.firstOrNull { it.isPartial }?.let {
                                context.toastGlobalWriteResult(it)
                            }
                        }
                    }
                )
            },
            dismissButton = {
                KaoriosTextButton(text = stringResource(R.string.cancel), onClick = {
                    haptic()
                    showResetConfirm = false
                })
            }
        )
    }

    KaoriosScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.features),
                navigationIcon = {
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            onBack()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_back),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                actions = {
                    if (hasRootAccess) {
                        KaoriosIconButton(
                            onClick = {
                                haptic()
                                showRootPropsDialog = true
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = stringResource(R.string.root_props_title),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            showHiddenSettingsDialog = true
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.cd_features_hidden_settings),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            showResetConfirm = true
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.cd_features_reset_defaults),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
            )
        }
    ) { padding ->
        val keyboxEnabled = FrameworkSettingsHelper.settingToBool(
            globalSnapshot[KaoriosFramework.KAORIOS_KEYBOX_ENABLED],
            false
        )
        val applyAllEnabled = FrameworkSettingsHelper.settingToBool(
            globalSnapshot[KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL],
            true
        )
        val applyAllMode = FrameworkSettingsHelper.applyAllModeRawToEnum(
            globalSnapshot[KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL_MODE]
        )
        val visibleAttestationRows = attestationRows.filter { row ->
            row.key != KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL || keyboxEnabled
        }
        val showSecureFlag = secureFlagWorking == true
        val showDividerBeforeDeviceRows = deviceSettingsRows.isNotEmpty() && visibleAttestationRows.isNotEmpty()
        val showDividerBeforeSecureFlag = showSecureFlag &&
            (visibleAttestationRows.isNotEmpty() || deviceSettingsRows.isNotEmpty())
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                KaoriosCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        visibleAttestationRows.forEachIndexed { index, row ->
                            when (row.key) {
                                KaoriosFramework.KAORIOS_KEYBOX_ENABLED -> {
                                    FrameworkBoolToggleRow(
                                        row = row,
                                        raw = globalSnapshot[row.key],
                                        onCheckedChange = { v ->
                                            if (!v) {
                                                persistKeyboxDisabledSideEffects()
                                            } else {
                                                persistBoolRow(row, true)
                                            }
                                        },
                                        onInfoClick = { infoDialogRow = row }
                                    )
                                }
                                KaoriosFramework.KAORIOS_KEYBOX_APPLY_ALL -> {
                                    FrameworkBoolToggleRow(
                                        row = row,
                                        raw = globalSnapshot[row.key],
                                        onCheckedChange = { persistBoolRow(row, it) },
                                        onInfoClick = { infoDialogRow = row }
                                    )
                                    if (applyAllEnabled) {
                                        Spacer(Modifier.height(8.dp))
                                        KeyboxApplyAllModeRow(
                                            selected = applyAllMode,
                                            onSelect = { persistApplyAllMode(it) }
                                        )
                                    }
                                }
                                else -> {
                                    FrameworkBoolToggleRow(
                                        row = row,
                                        raw = globalSnapshot[row.key],
                                        onCheckedChange = { persistBoolRow(row, it) },
                                        onInfoClick = { infoDialogRow = row }
                                    )
                                }
                            }
                            if (index < visibleAttestationRows.lastIndex || showDividerBeforeDeviceRows || showDividerBeforeSecureFlag) {
                                KaoriosDivider(Modifier.padding(vertical = 4.dp))
                            }
                        }
                        deviceSettingsRows.forEachIndexed { index, row ->
                            FrameworkBoolToggleRow(
                                row = row,
                                raw = globalSnapshot[row.key],
                                onCheckedChange = { persistBoolRow(row, it) },
                                onInfoClick = { infoDialogRow = row }
                            )
                            if (index < deviceSettingsRows.lastIndex || showDividerBeforeSecureFlag) {
                                KaoriosDivider(Modifier.padding(vertical = 4.dp))
                            }
                        }
                        if (showSecureFlag) {
                            SecureFlagToggleRow(
                                raw = globalSnapshot[KaoriosFramework.KAORIOS_SECURE_FLAG],
                                onToggle = { persistSecureFlag(it) },
                                onInfoClick = {
                                    val row = FrameworkBoolRow(
                                        titleRes = R.string.fw_secure_flag,
                                        key = KaoriosFramework.KAORIOS_SECURE_FLAG,
                                        descRes = R.string.fw_secure_flag_desc,
                                        defaultWhenUnset = false,
                                        infoKind = FeatureInfoKind.SECURE_FLAG,
                                        forceStopKind = FeatureForceStopKind.NONE,
                                    )
                                    infoDialogRow = row
                                }
                            )
                        }
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(64.dp))
            }
        }
    }
}

@Composable
private fun KeyboxApplyAllModeRow(
    selected: TrickyPackageMode,
    onSelect: (TrickyPackageMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = rememberKaoriosHapticCallback()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrickyPackageMode.entries.filter { it != TrickyPackageMode.SKIP }.forEach { mode ->
            val labelRes = when (mode) {
                TrickyPackageMode.AUTO -> R.string.fw_mode_auto
                TrickyPackageMode.LEAF_HACK -> R.string.fw_mode_leaf
                TrickyPackageMode.GENERATE -> R.string.fw_mode_gen
                TrickyPackageMode.SKIP -> R.string.fw_mode_skip
            }
            KaoriosChip(
                selected = selected == mode,
                onClick = {
                    haptic()
                    onSelect(mode)
                },
                label = {
                    Text(
                        stringResource(labelRes),
                        style = KaoriosTheme.typography.labelLarge,
                        maxLines = 1
                    )
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun FrameworkBoolToggleRow(
    row: FrameworkBoolRow,
    raw: String?,
    onCheckedChange: (Boolean) -> Unit,
    onInfoClick: () -> Unit,
) {
    val haptic = rememberKaoriosHapticCallback()
    val settingOn = FrameworkSettingsHelper.settingToBool(raw, row.defaultWhenUnset)
    val checked = if (row.invertedSetting) !settingOn else settingOn
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(row.titleRes),
                    style = KaoriosTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                KaoriosIconButton(
                    onClick = {
                        haptic()
                        onInfoClick()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = stringResource(R.string.cd_feature_info),
                        modifier = Modifier.size(18.dp),
                        tint = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(row.descRes),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }
        KaoriosSwitch(
            label = stringResource(row.titleRes),
            checked = checked,
            onCheckedChange = { v ->
                haptic()
                onCheckedChange(v)
            },
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun RootPropsDialog(
    systemManager: SystemManager,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(0) }
    var propKey by remember { mutableStateOf("") }
    var propValue by remember { mutableStateOf("") }
    var resetFlags by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf<String?>(null) }
    var isRunning by remember { mutableStateOf(false) }

    var resetpropBinary by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(systemManager) {
        resetpropBinary = withContext(Dispatchers.IO) {
            systemManager.checkResetpropAvailable()
        }
    }

    val tabs = buildList {
        add(stringResource(R.string.root_props_tab_get))
        add(stringResource(R.string.root_props_tab_set))
        if (resetpropBinary != null) add(stringResource(R.string.root_props_tab_reset))
    }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.root_props_title)) },
        text = {
            Column(
                modifier = Modifier
            ) {
                if (tabs.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabs.forEachIndexed { index, label ->
                            KaoriosChip(
                                selected = selectedTab == index,
                                onClick = {
                                    selectedTab = index
                                    resultText = null
                                },
                                label = { Text(label, style = KaoriosTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                KaoriosTextField(
                    value = propKey,
                    onValueChange = { propKey = it },
                    label = { Text(stringResource(R.string.root_props_key_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isRunning
                )

                if (selectedTab == 1 || selectedTab == 2) {
                    Spacer(Modifier.height(8.dp))
                    KaoriosTextField(
                        value = propValue,
                        onValueChange = { propValue = it },
                        label = { Text(stringResource(R.string.root_props_value_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !isRunning
                    )
                }

                if (selectedTab == 2 && resetpropBinary != null) {
                    Spacer(Modifier.height(8.dp))
                    KaoriosTextField(
                        value = resetFlags,
                        onValueChange = { resetFlags = it },
                        label = { Text(stringResource(R.string.root_props_flags_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !isRunning
                    )
                }

                Spacer(Modifier.height(12.dp))

                KaoriosTextButton(text = when (selectedTab) {
                            0 -> stringResource(R.string.root_props_getprop)
                            1 -> stringResource(R.string.root_props_setprop)
                            else -> stringResource(R.string.root_props_resetprop)
                        },
                    onClick = {
                        if (propKey.isBlank()) {
                            resultText = context.getString(R.string.root_props_failed)
                            return@KaoriosTextButton
                        }
                        scope.launch {
                            isRunning = true
                            resultText = null
                            val result = withContext(Dispatchers.IO) {
                                when (selectedTab) {
                                    0 -> {
                                        // getprop
                                        systemManager.getProp(propKey.trim(), "").ifEmpty { "[empty]" }
                                    }
                                    1 -> {
                                        // setprop
                                        if (systemManager.setProp(propKey.trim(), propValue)) {
                                            context.getString(R.string.root_props_success)
                                        } else {
                                            context.getString(R.string.root_props_failed)
                                        }
                                    }
                                    else -> {
                                        // resetprop
                                        if (resetpropBinary == null) {
                                            context.getString(R.string.root_props_no_binary)
                                        } else if (systemManager.runResetprop(resetFlags.trim(), propKey.trim(), propValue.ifBlank { null })) {
                                            context.getString(R.string.root_props_success)
                                        } else {
                                            context.getString(R.string.root_props_failed)
                                        }
                                    }
                                }
                            }
                            resultText = result
                            isRunning = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isRunning
                )

                resultText?.let { result ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = result,
                        style = KaoriosTheme.typography.bodySmall,
                        color = if (result == context.getString(R.string.root_props_success))
                            KaoriosTheme.colorScheme.primary
                        else
                            KaoriosTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.close), onClick = onDismiss)
        }
    )
}

@Composable
private fun SecureFlagToggleRow(
    raw: String?,
    onToggle: (Boolean) -> Unit,
    onInfoClick: () -> Unit,
) {
    val haptic = rememberKaoriosHapticCallback()
    val checked = FrameworkSettingsHelper.settingToBool(raw, false)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.fw_secure_flag),
                    style = KaoriosTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                KaoriosIconButton(
                    onClick = {
                        haptic()
                        onInfoClick()
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = stringResource(R.string.cd_feature_info),
                        modifier = Modifier.size(18.dp),
                        tint = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.fw_secure_flag_desc),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }
        KaoriosSwitch(
            label = stringResource(R.string.fw_secure_flag),
            checked = checked,
            onCheckedChange = { v ->
                haptic()
                onToggle(v)
            },
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
