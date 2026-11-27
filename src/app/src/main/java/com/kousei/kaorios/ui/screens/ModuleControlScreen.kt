package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.system.KaoriosHelperControl
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.components.KaoriosTopBar
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val StatusReadyGreen = Color(0xFF2E7D32)
private val StatusPendingAmber = Color(0xFFE65100)
private val StatusFailedRed = Color(0xFFC62828)

@Composable
fun ModuleControlScreen(
    systemManager: SystemManager,
    onBack: () -> Unit,
    onBackendChanged: () -> Unit = {}
) {
    val haptic = rememberKaoriosHapticCallback()
    val scope = rememberCoroutineScope()

    var snapshot by remember { mutableStateOf<KaoriosHelperControl.HelperProbeSnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var redactedDialogTitle by remember { mutableStateOf<String?>(null) }
    var redactedDialogBody by remember { mutableStateOf("") }

    suspend fun refreshProbe() {
        if (loading) return
        loading = true
        try {
            snapshot = systemManager.probeHelperModule()
            onBackendChanged()
        } finally {
            loading = false
        }
    }

    fun runCommandAction(block: () -> KaoriosHelperControl.CommandResult) {
        if (busyAction || loading) return
        busyAction = true
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { block() }
                feedbackBanner = res.success to res.summaryMessage
                snapshot = systemManager.probeHelperModule()
                onBackendChanged()
            } finally {
                busyAction = false
            }
        }
    }

    fun openRedactedConfig(engine: String) {
        if (busyAction || loading) return
        busyAction = true
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) { systemManager.helperConfigGetRedacted(engine) }
                if (res.success) {
                    redactedDialogTitle = engine.uppercase()
                    redactedDialogBody = res.stdout.ifBlank { "(empty)" }
                } else {
                    feedbackBanner = false to res.summaryMessage
                }
            } finally {
                busyAction = false
            }
        }
    }

    LaunchedEffect(Unit) { refreshProbe() }

    if (redactedDialogTitle != null) {
        KaoriosDialog(
            onDismissRequest = { redactedDialogTitle = null },
            scrollableText = false,
            title = {
                Text(stringResource(R.string.module_config_redacted_title, redactedDialogTitle.orEmpty()))
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = redactedDialogBody,
                        style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = KaoriosTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                KaoriosTextButton(
                    text = stringResource(R.string.close),
                    onClick = {
                        haptic()
                        redactedDialogTitle = null
                    }
                )
            }
        )
    }

    val currentSnapshot = snapshot
    val moduleReady = currentSnapshot?.rootAvailable == true && currentSnapshot.installed
    val orderedEngines = remember(currentSnapshot) {
        val statusMap = currentSnapshot?.statusInfo?.engines.orEmpty()
        KaoriosHelperControl.CONFIG_ENGINES.map { eng ->
            eng to statusMap[eng]
        }
    }

    IntegrityPage(
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.module_control_title),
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
                    KaoriosIconButton(
                        onClick = {
                            haptic()
                            scope.launch { refreshProbe() }
                        },
                        enabled = !loading && !busyAction,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (loading || busyAction) {
                            KaoriosProgressIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.diagnostics_refresh),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
        }
    ) {
        feedbackBanner?.let { (ok, msg) ->
            item(key = "feedback_banner") {
                ModuleFeedbackCard(
                    success = ok,
                    message = msg,
                    onDismiss = {
                        haptic()
                        feedbackBanner = null
                    }
                )
            }
        }

        item(key = "module_overview") {
            ModuleOverviewCard(
                snapshot = currentSnapshot,
                loading = loading
            )
        }

        item(key = "global_actions") {
            ModuleGlobalActionsCard(
                enabled = moduleReady && !busyAction && !loading,
                onSyncAll = {
                    haptic()
                    runCommandAction { systemManager.helperConfigSync("all") }
                },
                onPushAll = {
                    haptic()
                    runCommandAction {
                        val results = systemManager.pushAllAppConfigsToHelper()
                        val failed = results.filterValues { !it.success }
                        if (failed.isEmpty()) {
                            KaoriosHelperControl.CommandResult(
                                true,
                                0,
                                results.entries.joinToString("\n") { "${it.key}: ${it.value.summaryMessage}" },
                                ""
                            )
                        } else {
                            KaoriosHelperControl.CommandResult(
                                false,
                                1,
                                "",
                                failed.entries.joinToString("\n") { "${it.key}: ${it.value.summaryMessage}" }
                            )
                        }
                    }
                },
                onMigrateAll = {
                    haptic()
                    runCommandAction { systemManager.helperConfigMigrate("all") }
                },
                onReloadAll = {
                    haptic()
                    runCommandAction { systemManager.helperReload("all") }
                }
            )
        }

        items(orderedEngines, key = { it.first }) { (engineName, engStatus) ->
            EngineControlCard(
                engineName = engineName,
                engineStatus = engStatus,
                actionsEnabled = moduleReady && !busyAction && !loading,
                onToggleEnable = { targetEnabled ->
                    haptic()
                    runCommandAction { systemManager.helperSetEngineEnabled(engineName, targetEnabled) }
                },
                onReload = {
                    haptic()
                    runCommandAction { systemManager.helperReload(engineName) }
                },
                onSync = {
                    haptic()
                    runCommandAction { systemManager.helperConfigSync(engineName) }
                },
                onPush = {
                    haptic()
                    runCommandAction { systemManager.helperControl.pushEngineFromAppSettings(engineName) }
                },
                onMigrate = {
                    haptic()
                    runCommandAction { systemManager.helperConfigMigrate(engineName) }
                },
                onRollback = {
                    haptic()
                    runCommandAction { systemManager.helperConfigRollback(engineName) }
                },
                onValidate = {
                    haptic()
                    runCommandAction { systemManager.helperConfigValidate(engineName) }
                },
                onViewConfig = {
                    haptic()
                    openRedactedConfig(engineName)
                }
            )
        }
    }
}

@Composable
private fun ModuleFeedbackCard(
    success: Boolean,
    message: String,
    onDismiss: () -> Unit
) {
    val accent = if (success) StatusReadyGreen else StatusFailedRed
    KaoriosCard {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (success) {
                        stringResource(R.string.module_command_success, "")
                    } else {
                        stringResource(R.string.module_command_failed, "")
                    }.trim().trimEnd(':'),
                    style = KaoriosTheme.typography.titleSmall,
                    color = accent
                )
                KaoriosTextButton(text = stringResource(R.string.close), onClick = onDismiss)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = KaoriosTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ModuleOverviewCard(
    snapshot: KaoriosHelperControl.HelperProbeSnapshot?,
    loading: Boolean
) {
    val statusText = when {
        loading && snapshot == null -> stringResource(R.string.module_status_checking)
        snapshot?.rootAvailable == false -> stringResource(R.string.module_status_error)
        snapshot?.installed != true -> stringResource(R.string.module_status_inactive)
        snapshot.error != null -> stringResource(R.string.module_status_error)
        snapshot.statusInfo?.moduleActive == true -> stringResource(R.string.module_status_active)
        snapshot.installed -> stringResource(R.string.module_status_disabled_marker)
        else -> stringResource(R.string.module_status_inactive)
    }
    val statusColor = when {
        loading && snapshot == null -> KaoriosTheme.colorScheme.onSurfaceVariant
        snapshot?.installed == true && snapshot.statusInfo?.moduleActive == true && snapshot.error == null -> StatusReadyGreen
        snapshot?.installed == true && snapshot.statusInfo?.moduleActive == false -> StatusPendingAmber
        else -> StatusFailedRed
    }

    KaoriosCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.module_status_title),
                    style = KaoriosTheme.typography.titleSmall,
                    color = KaoriosTheme.colorScheme.primary
                )
                StatusPill(text = statusText, color = statusColor)
            }

            if (snapshot != null && !snapshot.rootAvailable) {
                Text(
                    text = stringResource(R.string.module_no_root),
                    style = KaoriosTheme.typography.bodySmall,
                    color = StatusFailedRed
                )
            }

            val ver = snapshot?.versionInfo?.version ?: snapshot?.statusInfo?.moduleVersion
            if (!ver.isNullOrBlank()) {
                val protoVer = snapshot?.versionInfo?.protocolVersion ?: 1
                val schemaVer = snapshot?.statusInfo?.schemaVersion
                    ?: snapshot?.versionInfo?.statusSchemaVersion ?: 1
                Text(
                    text = stringResource(R.string.module_version_label, ver, protoVer, schemaVer),
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = KaoriosTheme.colorScheme.onSurface
                )
            }

            val caps = snapshot?.versionInfo?.capabilities?.activeNames().orEmpty()
            if (caps.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.module_capabilities_label, caps.joinToString(", ")),
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }

            val err = snapshot?.error
            if (!err.isNullOrBlank() && snapshot.rootAvailable) {
                Text(
                    text = err,
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = StatusFailedRed
                )
            }

            Text(
                text = stringResource(R.string.module_contract_notice),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ModuleGlobalActionsCard(
    enabled: Boolean,
    onSyncAll: () -> Unit,
    onPushAll: () -> Unit,
    onMigrateAll: () -> Unit,
    onReloadAll: () -> Unit
) {
    KaoriosCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.module_global_actions_title),
                style = KaoriosTheme.typography.titleSmall,
                color = KaoriosTheme.colorScheme.primary
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosOutlinedButton(
                    onClick = onSyncAll,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_sync_all))
                }
                KaoriosOutlinedButton(
                    onClick = onPushAll,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_push_all))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosOutlinedButton(
                    onClick = onMigrateAll,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_migrate_all))
                }
                KaoriosOutlinedButton(
                    onClick = onReloadAll,
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_reload_all))
                }
            }
        }
    }
}

@Composable
private fun EngineControlCard(
    engineName: String,
    engineStatus: KaoriosHelperControl.EngineStatusInfo?,
    actionsEnabled: Boolean,
    onToggleEnable: (Boolean) -> Unit,
    onReload: () -> Unit,
    onSync: () -> Unit,
    onPush: () -> Unit,
    onMigrate: () -> Unit,
    onRollback: () -> Unit,
    onValidate: () -> Unit,
    onViewConfig: () -> Unit
) {
    val rawStatus = engineStatus?.status ?: "UNKNOWN"
    val statusColor = engineStatusColor(rawStatus)
    val isRuntime = engineName in KaoriosHelperControl.RUNTIME_ENGINES
    val isEnabled = engineStatus?.enabled == true

    KaoriosCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.module_engine_title, engineName.uppercase()),
                    style = KaoriosTheme.typography.titleSmall,
                    color = KaoriosTheme.colorScheme.primary
                )
                StatusPill(text = rawStatus, color = statusColor)
            }

            if (engineStatus != null) {
                Text(
                    text = stringResource(
                        R.string.module_engine_generation,
                        engineStatus.storedGeneration,
                        engineStatus.requestedGeneration,
                        engineStatus.appliedGeneration
                    ),
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = KaoriosTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        R.string.module_engine_hook_label,
                        engineStatus.hookInitialized,
                        if (engineStatus.runtimeAvailable) stringResource(R.string.diagnostics_yes) else stringResource(R.string.diagnostics_no),
                        if (engineStatus.pendingReload) stringResource(R.string.diagnostics_yes) else stringResource(R.string.diagnostics_no)
                    ),
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }

            if (engineName == "kaorios") {
                Text(
                    text = stringResource(R.string.module_engine_storage_only),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }

            val detailText = engineStatus?.details.orEmpty()
            val errorText = engineStatus?.lastError.orEmpty()
            if (detailText.isNotBlank() || errorText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(KaoriosTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(8.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (detailText.isNotBlank()) {
                            Text(
                                text = detailText,
                                style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = KaoriosTheme.colorScheme.onSurface
                            )
                        }
                        if (errorText.isNotBlank()) {
                            Text(
                                text = errorText,
                                style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = StatusFailedRed
                            )
                        }
                    }
                }
            }

            if (isRuntime) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KaoriosOutlinedButton(
                        onClick = { onToggleEnable(!isEnabled) },
                        enabled = actionsEnabled,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (isEnabled) stringResource(R.string.module_action_disable)
                            else stringResource(R.string.module_action_enable)
                        )
                    }
                    KaoriosOutlinedButton(
                        onClick = onReload,
                        enabled = actionsEnabled,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.module_action_reload))
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosOutlinedButton(
                    onClick = onSync,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_sync))
                }
                KaoriosOutlinedButton(
                    onClick = onPush,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_push))
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosOutlinedButton(
                    onClick = onMigrate,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_migrate))
                }
                KaoriosOutlinedButton(
                    onClick = onRollback,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_rollback))
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosOutlinedButton(
                    onClick = onValidate,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_validate))
                }
                KaoriosOutlinedButton(
                    onClick = onViewConfig,
                    enabled = actionsEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.module_action_view_config))
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = KaoriosTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun engineStatusColor(status: String): Color = when (status) {
    "READY", "DEVICE_UNVERIFIED" -> StatusReadyGreen
    "PENDING_RELOAD", "INCOMPLETE_RUNTIME" -> StatusPendingAmber
    "FAILED", "INVALID_CONFIG" -> StatusFailedRed
    else -> KaoriosTheme.colorScheme.onSurfaceVariant
}
