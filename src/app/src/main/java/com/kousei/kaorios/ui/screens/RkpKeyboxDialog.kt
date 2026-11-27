package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kousei.kaorios.R
import com.kousei.kaorios.data.KeyboxSummaryResult
import com.kousei.kaorios.data.RkpGenerationEvent
import com.kousei.kaorios.data.RkpKeyboxGenerator
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.components.KaoriosButton
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private sealed interface RkpUiState {
    data object Idle : RkpUiState
    data class Running(val statusText: String) : RkpUiState
    data class Success(val keyboxXml: String, val summary: KeyboxSummaryResult) : RkpUiState
    data class Error(val reason: String, val fullLog: String) : RkpUiState
}

@Composable
fun RkpKeyboxDialog(
    systemManager: SystemManager,
    onDismiss: () -> Unit,
    onApplyKeybox: (String) -> Unit,
    onExportKeybox: (String) -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    var uiState by remember { mutableStateOf<RkpUiState>(RkpUiState.Idle) }
    val logs = remember { mutableStateListOf<String>() }
    var currentJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()

    fun startGeneration() {
        logs.clear()
        uiState = RkpUiState.Running(context.getString(R.string.fw_keybox_rkp_status_starting))
        currentJob?.cancel()
        currentJob = scope.launch {
            RkpKeyboxGenerator.generateKeybox(context, systemManager).collect { event ->
                when (event) {
                    is RkpGenerationEvent.Status -> {
                        val friendlyStatus = when (event.message) {
                            "CHECKING_ROOT" -> context.getString(R.string.fw_keybox_rkp_status_root)
                            "LOCATING_RKPD" -> context.getString(R.string.fw_keybox_rkp_status_rkpd)
                            "STAGING_ASSETS" -> context.getString(R.string.fw_keybox_rkp_status_staging)
                            "GENERATING" -> context.getString(R.string.fw_keybox_rkp_status_generating)
                            "HARVESTING" -> context.getString(R.string.fw_keybox_rkp_status_harvesting)
                            else -> event.message
                        }
                        uiState = RkpUiState.Running(friendlyStatus)
                    }
                    is RkpGenerationEvent.Log -> {
                        logs.add(event.line)
                    }
                    is RkpGenerationEvent.Success -> {
                        uiState = RkpUiState.Success(event.keyboxXml, event.summary)
                    }
                    is RkpGenerationEvent.Failure -> {
                        uiState = RkpUiState.Error(event.error, event.fullLog)
                    }
                }
            }
        }
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    KaoriosDialog(
        onDismissRequest = {
            if (uiState !is RkpUiState.Running) {
                onDismiss()
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = KaoriosTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = stringResource(R.string.fw_keybox_rkp_title),
                    style = KaoriosTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (val state = uiState) {
                    is RkpUiState.Idle -> {
                        Text(
                            text = stringResource(R.string.fw_keybox_rkp_desc),
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )

                        KaoriosCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fw_keybox_rkp_req_title),
                                    style = KaoriosTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = KaoriosTheme.colorScheme.primary
                                )
                                Text(
                                    text = "• " + stringResource(R.string.fw_keybox_rkp_req_root),
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "• " + stringResource(R.string.fw_keybox_rkp_req_qcom),
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "• " + stringResource(R.string.fw_keybox_rkp_req_net),
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        KaoriosButton(
                            onClick = {
                                haptic()
                                startGeneration()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.fw_keybox_rkp_start_btn))
                        }
                    }

                    is RkpUiState.Running -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KaoriosProgressIndicator(modifier = Modifier.size(20.dp))
                            Text(
                                text = state.statusText,
                                style = KaoriosTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = KaoriosTheme.colorScheme.primary
                            )
                        }

                        KaoriosCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                            ) {
                                items(logs) { line ->
                                    Text(
                                        text = line,
                                        style = KaoriosTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        ),
                                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    is RkpUiState.Success -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = KaoriosTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = stringResource(R.string.fw_keybox_rkp_success_title),
                                style = KaoriosTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = KaoriosTheme.colorScheme.primary
                            )
                        }

                        KaoriosCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val info = (state.summary as? KeyboxSummaryResult.Ok)?.info
                                val deviceId = info?.deviceId?.takeUnless { it.isNullOrBlank() } ?: "Qualcomm RKP"
                                val algs = info?.keyAlgorithmsDisplay?.takeUnless { it.isNullOrBlank() } ?: "ECDSA"
                                val certCount = info?.totalPemPiecesFor("ECDSA") ?: 4

                                Text(
                                    text = "${stringResource(R.string.fw_keybox_summary_label_device_id)}: $deviceId",
                                    style = KaoriosTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${stringResource(R.string.fw_keybox_summary_label_key_algorithm)}: $algs",
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${stringResource(R.string.fw_keybox_summary_label_ecdsa)}: $certCount",
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.fw_keybox_picker_disables_auto),
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KaoriosButton(
                                onClick = {
                                    haptic()
                                    onApplyKeybox(state.keyboxXml)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.fw_keybox_picker_apply))
                            }

                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    onExportKeybox(state.keyboxXml)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.fw_keybox_rkp_export_btn))
                            }
                        }
                    }

                    is RkpUiState.Error -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                tint = KaoriosTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                            val errorMsg = when (state.reason) {
                                "ROOT_NOT_AVAILABLE" -> stringResource(R.string.fw_keybox_rkp_err_root)
                                "HAL_UNAVAILABLE", "HAL_SERVICE_UNAVAILABLE" -> stringResource(R.string.fw_keybox_rkp_err_hal)
                                "RKPD_NOT_FOUND" -> stringResource(R.string.fw_keybox_rkp_err_rkpd)
                                "HAL_REJECTED_CSR_V2" -> stringResource(R.string.fw_keybox_rkp_err_csrf)
                                "NETWORK_ERROR" -> stringResource(R.string.fw_keybox_rkp_err_network)
                                else -> stringResource(R.string.fw_keybox_rkp_err_generic, state.reason)
                            }
                            Text(
                                text = errorMsg,
                                style = KaoriosTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = KaoriosTheme.colorScheme.error
                            )
                        }

                        KaoriosCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                            ) {
                                items(logs) { line ->
                                    Text(
                                        text = line,
                                        style = KaoriosTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp
                                        ),
                                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    val logDump = logs.joinToString("\n")
                                    clipboardManager.setText(AnnotatedString(logDump))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.fw_keybox_rkp_copy_log))
                            }

                            KaoriosButton(
                                onClick = {
                                    haptic()
                                    startGeneration()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (uiState !is RkpUiState.Running) {
                KaoriosTextButton(
                    onClick = {
                        haptic()
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    )
}
