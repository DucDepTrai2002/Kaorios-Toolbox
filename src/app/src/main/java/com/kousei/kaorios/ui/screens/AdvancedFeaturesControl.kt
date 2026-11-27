package com.kousei.kaorios.ui.screens

import android.provider.Settings
import android.security.kaorios.settings.AdvancedPolicyClient
import com.kousei.kaorios.system.AdvancedPolicyRuntimeState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.system.AdvancedFeaturesState
import com.kousei.kaorios.system.AdvancedFeaturesStateController
import com.kousei.kaorios.system.toastGlobalWriteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AdvancedFeaturesControl(
    val checked: Boolean,
    val enabled: Boolean,
    val descriptionRes: Int,
    val onCheckedChange: (Boolean) -> Unit,
    val warning: String?,
    val desiredEnabled: Boolean,
    val canRetry: Boolean,
    val onRetry: () -> Unit
)

/** Shared by both settings layouts: no optimistic enable and only one write at a time. */
@Composable
internal fun rememberAdvancedFeaturesControl(systemManager: SystemManager): AdvancedFeaturesControl {
    var backend by remember(systemManager) { mutableStateOf(systemManager.detectBackend()) }
    LaunchedEffect(systemManager) {
        backend = systemManager.detectBackendWithHelper(probeRootIfNeeded = false)
    }
    if (!backend.hasAnyBackend) {
        return AdvancedFeaturesControl(
            checked = false, enabled = false, descriptionRes = R.string.backend_required,
            onCheckedChange = {}, warning = null, desiredEnabled = false,
            canRetry = false, onRetry = {}
        )
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(systemManager) { mutableStateOf(AdvancedFeaturesState()) }
    var loaded by remember(systemManager) { mutableStateOf(false) }
    var working by remember(systemManager) { mutableStateOf(false) }
    val controller = remember(systemManager, context, backend.hasFramework) {
        AdvancedFeaturesStateController(
            readDesired = systemManager::isAdvancedFeaturesEnabled,
            readPolicyStatus = {
                if (!backend.hasFramework) {
                    null
                } else {
                    runCatching {
                        AdvancedPolicyClient.getRuntimeStatus()?.let {
                            AdvancedPolicyRuntimeState(it.serviceReady, it.enabled, it.generationToken)
                        }
                    }.getOrNull()
                }
            },
            readGeneration = { Settings.Global.getString(context.contentResolver, KaoriosFramework.KAORIOS_TIME) },
            writeDesired = { requested ->
                systemManager.putGlobalString(
                    KaoriosFramework.KAORIOS_ADVANCED_FEATURES,
                    if (requested) "1" else "0"
                )
            }
        )
    }

    LaunchedEffect(controller) {
        state = withContext(Dispatchers.IO) { controller.load() }
        loaded = true
    }

    val warning = when {
        state.desiredEnabled && state.policyStatus?.serviceReady != true ->
            context.getString(R.string.advanced_policy_unavailable)
        state.propagationUncertain -> context.getString(R.string.advanced_policy_pending)
        else -> null
    }?.let { message ->
        message + if (state.desiredEnabled) "\n" + context.getString(R.string.advanced_desired_retained) else ""
    }

    return AdvancedFeaturesControl(
        checked = state.desiredEnabled,
        enabled = loaded && !working,
        descriptionRes = R.string.advanced_features_desc,
        warning = warning,
        desiredEnabled = state.desiredEnabled,
        canRetry = state.needsRecheck,
        onRetry = {
            if (loaded && !working && state.needsRecheck) {
                working = true
                scope.launch {
                    try {
                        val current = state
                        state = withContext(Dispatchers.IO) { controller.recheck(current) }
                    } finally {
                        working = false
                    }
                }
            }
        },
        onCheckedChange = { requested ->
            if (loaded && !working && (requested || state.desiredEnabled)) {
                working = true
                scope.launch {
                    try {
                        val current = state
                        val update = withContext(Dispatchers.IO) { controller.setEnabled(current, requested) }
                        state = update.state
                        update.writeResult?.takeIf { !it.success }?.let { context.toastGlobalWriteResult(it) }
                    } finally {
                        working = false
                    }
                }
            }
        }
    )
}
