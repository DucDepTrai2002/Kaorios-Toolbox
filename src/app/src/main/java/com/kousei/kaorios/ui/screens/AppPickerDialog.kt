package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Refresh
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.data.InstalledAppGroups
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.data.InstalledAppItem
import coil.compose.AsyncImage

@Composable
fun AppPickerContent(
    appGroups: InstalledAppGroups?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    multiSelect: Boolean = false,
    selectedPackages: Set<String> = emptySet(),
    onSelectionChange: (Set<String>) -> Unit = {},
    onSelect: ((InstalledAppItem) -> Unit)? = null,
    maxDialogListHeight: androidx.compose.ui.unit.Dp = (LocalConfiguration.current.screenHeightDp * 0.55f).dp.coerceIn(200.dp, 460.dp)
) {
    val haptic = rememberKaoriosHapticCallback()
    var selectedTab by remember { mutableIntStateOf(0) }
    var keyword by remember { mutableStateOf("") }

    val userApps = appGroups?.userApps ?: emptyList()
    val systemApps = appGroups?.systemApps ?: emptyList()
    val activeList = if (selectedTab == 0) userApps else systemApps
    val normalizedKeyword = keyword.trim()
    val filtered = if (normalizedKeyword.isEmpty()) {
        activeList
    } else {
        activeList.filter {
            it.appLabel.contains(normalizedKeyword, ignoreCase = true) ||
                it.packageName.contains(normalizedKeyword, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = maxDialogListHeight),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KaoriosTextField(
            value = keyword, onValueChange = { keyword = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.fw_search_app_hint)) }, singleLine = true
        )
        KaoriosTabs(
            labels = listOf(stringResource(R.string.fw_user_apps_count, userApps.size),
                stringResource(R.string.fw_system_apps_count, systemApps.size)),
            selectedIndex = selectedTab, onSelect = { haptic(); selectedTab = it }
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = maxDialogListHeight),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isLoading) {
                item(key = "loading") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center) {
                        KaoriosProgressIndicator()
                    }
                }
            } else if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(stringResource(R.string.fw_app_list_empty), style = KaoriosTheme.typography.bodyMedium,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                }
            } else {
                items(filtered, key = { "${it.packageName}#${it.isSystemApp}" }) { app ->
                    val checked = multiSelect && app.packageName in selectedPackages
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickable {
                                haptic()
                                if (multiSelect) {
                                    val updated = if (checked) {
                                        selectedPackages - app.packageName
                                    } else {
                                        selectedPackages + app.packageName
                                    }
                                    onSelectionChange(updated)
                                } else {
                                    onSelect?.invoke(app)
                                }
                            }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (app.appIcon != null) {
                            AsyncImage(app.appIcon, null, Modifier.size(28.dp))
                        } else {
                            Icon(Icons.Default.Apps, null, Modifier.size(28.dp), tint = KaoriosTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.appLabel, style = KaoriosTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(app.packageName, style = KaoriosTheme.typography.bodySmall, color = KaoriosTheme.colorScheme.onSurfaceVariant)
                        }
                        if (multiSelect) {
                            KaoriosCheckbox(
                                checked = checked,
                                onCheckedChange = null,
                                label = app.appLabel
                            )
                        }
                    }
                }
            }
            item(key = "refresh") {
                KaoriosOutlinedButton(onClick = { haptic(); onRefresh() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Refresh, null, Modifier.padding(end = 6.dp))
                    Text(stringResource(R.string.fw_reload_apps))
                }
            }
        }
    }
}

@Composable
fun AppPickerDialog(
    appGroups: InstalledAppGroups?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (InstalledAppItem) -> Unit,
    multiSelect: Boolean = false,
    initialSelection: Set<String> = emptySet(),
    onConfirmSelection: ((Set<String>) -> Unit)? = null,
    titleRes: Int = R.string.fw_select_app_title,
    applyOnTap: Boolean = false,
    onSelectionChange: ((Set<String>) -> Unit)? = null
) {
    val haptic = rememberKaoriosHapticCallback()
    var selectedPackages by remember { mutableStateOf(initialSelection) }

    KaoriosDialog(
        scrollableText = false,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            AppPickerContent(
                appGroups = appGroups,
                isLoading = isLoading,
                onRefresh = onRefresh,
                multiSelect = multiSelect,
                selectedPackages = selectedPackages,
                onSelectionChange = { updated ->
                    selectedPackages = updated
                    if (applyOnTap) onSelectionChange?.invoke(updated)
                },
                onSelect = onSelect
            )
        },
        confirmButton = {
            KaoriosTextButton(
                text = stringResource(if (multiSelect && !applyOnTap) R.string.fw_apply_selection else R.string.close),
                onClick = {
                    haptic()
                    if (multiSelect && !applyOnTap) onConfirmSelection?.invoke(selectedPackages) else onDismiss()
                })
        }
    )
}
