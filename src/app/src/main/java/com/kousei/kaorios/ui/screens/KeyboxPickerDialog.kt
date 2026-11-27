package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VpnKey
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.data.KeyboxItem
import com.kousei.kaorios.data.KeyboxStatus
import com.kousei.kaorios.data.KeyboxStatusRepository
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.components.KaoriosTextField
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private sealed interface KeyboxPickerLoadState {
    data object Loading : KeyboxPickerLoadState
    data class Success(val status: KeyboxStatus) : KeyboxPickerLoadState
    data class Error(val message: String?) : KeyboxPickerLoadState
}

@Composable
internal fun KeyboxPickerDialog(
    onDismiss: () -> Unit,
    onApply: (KeyboxItem) -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    val scope = rememberCoroutineScope()
    var loadState by remember { mutableStateOf<KeyboxPickerLoadState>(KeyboxPickerLoadState.Loading) }
    var searchQuery by remember { mutableStateOf("") }
    var detailItem by remember { mutableStateOf<KeyboxItem?>(null) }

    fun loadKeyboxes() {
        loadState = KeyboxPickerLoadState.Loading
        scope.launch {
            try {
                val result = KeyboxStatusRepository.fetch()
                loadState = KeyboxPickerLoadState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadState = KeyboxPickerLoadState.Error(e.message)
            }
        }
    }

    LaunchedEffect(Unit) {
        loadKeyboxes()
    }

    val allKeyboxes = (loadState as? KeyboxPickerLoadState.Success)?.status?.keyboxes.orEmpty()
    val filtered = remember(allKeyboxes, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            allKeyboxes
        } else {
            allKeyboxes.filter { kb ->
                kb.name.lowercase().contains(q) ||
                    (kb.deviceId?.lowercase()?.contains(q) == true) ||
                    kb.source.lowercase().contains(q) ||
                    kb.status.lowercase().contains(q) ||
                    kb.algorithms.any { it.lowercase().contains(q) }
            }
        }
    }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        scrollableText = false,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.fw_keybox_picker_title),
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
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.fw_keybox_picker_subtitle),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )

                when (val state = loadState) {
                    KeyboxPickerLoadState.Loading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KaoriosProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = KaoriosTheme.colorScheme.primary
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(
                                text = stringResource(R.string.downloading_data),
                                style = KaoriosTheme.typography.bodyMedium,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is KeyboxPickerLoadState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.fw_keybox_picker_unavailable),
                                style = KaoriosTheme.typography.bodyMedium,
                                color = KaoriosTheme.colorScheme.error
                            )
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    loadKeyboxes()
                                }
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                    is KeyboxPickerLoadState.Success -> {
                        KaoriosTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.fw_keybox_picker_search_hint)) },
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
                                    if (allKeyboxes.isEmpty()) R.string.fw_keybox_picker_empty
                                    else R.string.fw_keybox_picker_empty
                                ),
                                style = KaoriosTheme.typography.bodyMedium,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        } else {
                            val configuration = LocalConfiguration.current
                            val maxDialogListHeight = (configuration.screenHeightDp * 0.55f).dp.coerceIn(200.dp, 460.dp)

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxDialogListHeight),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = filtered,
                                    key = { it.id }
                                ) { kb ->
                                    KeyboxItemRow(
                                        keybox = kb,
                                        onInfoClick = {
                                            haptic()
                                            detailItem = kb
                                        },
                                        onApplyClick = {
                                            haptic()
                                            onApply(kb)
                                        }
                                    )
                                }
                            }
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

    detailItem?.let { kb ->
        KeyboxItemDetailDialog(
            keybox = kb,
            onDismiss = { detailItem = null },
            onApply = {
                detailItem = null
                onApply(kb)
            }
        )
    }
}

@Composable
private fun KeyboxItemRow(
    keybox: KeyboxItem,
    onInfoClick: () -> Unit,
    onApplyClick: () -> Unit
) {
    val isStrong = keybox.status.lowercase() == "strong"
    val statusBg = if (isStrong) KaoriosTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                   else KaoriosTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val statusColor = if (isStrong) KaoriosTheme.colorScheme.primary
                      else KaoriosTheme.colorScheme.tertiary

    KaoriosCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.VpnKey,
                    contentDescription = null,
                    tint = KaoriosTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )

                Text(
                    text = keybox.name,
                    style = KaoriosTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.wrapContentWidth()
                ) {
                    if (keybox.isRkp) {
                        Box(
                            modifier = Modifier
                                .wrapContentWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(KaoriosTheme.colorScheme.primary)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.fw_keybox_picker_rkp),
                                style = KaoriosTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KaoriosTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .wrapContentWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(statusBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = keybox.status.replaceFirstChar { it.uppercase() },
                            style = KaoriosTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = statusColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                KaoriosIconButton(
                    onClick = onInfoClick,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = stringResource(R.string.fw_keybox_picker_details),
                        modifier = Modifier.size(16.dp),
                        tint = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val certsText = stringResource(R.string.fw_keybox_picker_certs, keybox.certificateCount)
                val algText = if (keybox.algorithms.isNotEmpty()) keybox.algorithms.joinToString("/") else "unknown"
                val subtitle = "$certsText · $algText · ${keybox.source}"

                Text(
                    text = subtitle,
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 28.dp, end = 8.dp)
                )

                KaoriosOutlinedButton(
                    onClick = onApplyClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.fw_keybox_picker_apply),
                        style = KaoriosTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyboxItemDetailDialog(
    keybox: KeyboxItem,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = keybox.name,
                style = KaoriosTheme.typography.titleMedium,
                color = KaoriosTheme.colorScheme.primary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailField("ID", "#${keybox.id}")
                DetailField("Device ID", keybox.deviceId ?: "N/A")
                DetailField("Status", keybox.status.replaceFirstChar { it.uppercase() })
                DetailField("RKP Support", if (keybox.isRkp) "Yes (Hardware Attestation)" else "No")
                DetailField("Total Certificates", "${keybox.certificateCount}")
                DetailField("Algorithms", keybox.algorithms.joinToString(", "))
                if (keybox.certificateDetails.isNotEmpty()) {
                    val breakdown = keybox.certificateDetails.joinToString(", ") { "${it.algorithm}: ${it.count}" }
                    DetailField("Chain Details", breakdown)
                }
                DetailField("Source", keybox.source)
                DetailField("Added Date", keybox.uploadedAt ?: "N/A")
            }
        },
        confirmButton = {
            KaoriosTextButton(
                onClick = {
                    haptic()
                    onApply()
                }
            ) {
                Text(stringResource(R.string.fw_keybox_picker_apply))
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
private fun DetailField(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = KaoriosTheme.typography.labelSmall,
            color = KaoriosTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = KaoriosTheme.typography.bodyMedium,
            color = KaoriosTheme.colorScheme.onSurface
        )
    }
}
