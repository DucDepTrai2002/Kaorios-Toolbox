package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.data.PifDeviceCatalog
import com.kousei.kaorios.data.PifDevicePreset
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.components.KaoriosTextField
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme

@Composable
fun PifDevicePickerDialog(
    onDismiss: () -> Unit,
    onApply: (PifDevicePreset) -> Unit
) {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()
    var presets by remember(context) { mutableStateOf(PifDeviceCatalog.loadPifPresets(context)) }
    var searchQuery by remember { mutableStateOf("") }
    var detailPreset by remember { mutableStateOf<PifDevicePreset?>(null) }

    val filtered = remember(presets, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            presets
        } else {
            presets.filter {
                it.name.lowercase().contains(q) ||
                    it.model.lowercase().contains(q) ||
                    it.device.lowercase().contains(q) ||
                    it.product.lowercase().contains(q) ||
                    it.fingerprint.lowercase().contains(q)
            }
        }
    }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.fw_pif_presets_title),
                    style = KaoriosTheme.typography.titleMedium,
                    color = KaoriosTheme.colorScheme.primary
                )
                KaoriosIconButton(
                    onClick = {
                        haptic()
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.fw_pif_presets_source),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
                KaoriosTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.fw_pif_presets_search_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            KaoriosIconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null,
                    singleLine = true
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(
                            if (presets.isEmpty()) R.string.fw_pif_presets_unavailable
                            else R.string.fw_pif_presets_empty
                        ),
                        style = KaoriosTheme.typography.bodyMedium,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                    if (presets.isEmpty()) {
                        KaoriosTextButton(onClick = {
                            haptic()
                            presets = PifDeviceCatalog.loadPifPresets(context)
                        }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filtered,
                            key = { it.fingerprint }
                        ) { preset ->
                            PifPresetRowItem(
                                preset = preset,
                                onInfoClick = {
                                    haptic()
                                    detailPreset = preset
                                },
                                onApplyClick = {
                                    haptic()
                                    onApply(preset)
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(
                onClick = {
                    haptic()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.close))
            }
        }
    )

    detailPreset?.let { preset ->
        PifPresetDetailDialog(
            preset = preset,
            onDismiss = { detailPreset = null },
            onApply = {
                detailPreset = null
                onApply(preset)
            }
        )
    }
}

@Composable
private fun PifPresetRowItem(
    preset: PifDevicePreset,
    onInfoClick: () -> Unit,
    onApplyClick: () -> Unit
) {
    KaoriosCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = KaoriosTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = preset.name,
                    style = KaoriosTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${stringResource(R.string.fw_pif_presets_launch_sdk, preset.deviceInitialSdkInt)} · ${stringResource(R.string.fw_pif_presets_security_patch, preset.securityPatch)}",
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            KaoriosIconButton(
                onClick = onInfoClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(R.string.fw_pif_presets_details),
                    modifier = Modifier.size(18.dp),
                    tint = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }

            KaoriosOutlinedButton(
                onClick = onApplyClick
            ) {
                Text(
                    text = stringResource(R.string.fw_pif_presets_apply),
                    style = KaoriosTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun PifPresetDetailDialog(
    preset: PifDevicePreset,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = preset.name,
                style = KaoriosTheme.typography.titleMedium,
                color = KaoriosTheme.colorScheme.primary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetDetailField("MODEL", preset.model)
                PresetDetailField("DEVICE", preset.device)
                PresetDetailField("PRODUCT", preset.product)
                PresetDetailField("FINGERPRINT", preset.fingerprint)
                PresetDetailField("SECURITY_PATCH", preset.securityPatch)
                PresetDetailField("DEVICE_INITIAL_SDK_INT", preset.deviceInitialSdkInt)
            }
        },
        confirmButton = {
            KaoriosTextButton(
                onClick = {
                    haptic()
                    onApply()
                }
            ) {
                Text(stringResource(R.string.fw_pif_presets_apply))
            }
        },
        dismissButton = {
            KaoriosTextButton(
                onClick = {
                    haptic()
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun PresetDetailField(label: String, value: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = KaoriosTheme.typography.labelSmall,
            color = KaoriosTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = KaoriosTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = KaoriosTheme.colorScheme.onSurface
        )
    }
}
