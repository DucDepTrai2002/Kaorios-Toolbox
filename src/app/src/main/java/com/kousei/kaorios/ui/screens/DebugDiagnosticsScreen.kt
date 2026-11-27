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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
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
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosTopBar
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Màn "Chẩn đoán" tập trung mọi trạng thái hook vào một chỗ:
 * framework hook, native lib và trạng thái module kaorioshelper.
 */
@Composable
fun DebugDiagnosticsScreen(systemManager: SystemManager, onBack: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    val scope = rememberCoroutineScope()

    var frameworkHook by remember { mutableStateOf<FrameworkHookDiagnosticState?>(null) }
    var nativeDiagnostic by remember { mutableStateOf<NativeDiagnosticUiState?>(null) }
    var helperSnapshot by remember { mutableStateOf<KaoriosHelperControl.HelperProbeSnapshot?>(null) }
    var debugLogText by remember { mutableStateOf("") }
    var debugLogLoading by remember { mutableStateOf(false) }
    var nativeLoading by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    suspend fun reloadAll() {
        if (refreshing || nativeLoading) return
        refreshing = true
        try {
            frameworkHook = withContext(Dispatchers.IO) { queryFrameworkHookDiagnostic(systemManager) }
            nativeDiagnostic = withContext(Dispatchers.IO) { queryNativeDiagnosticState() }
            helperSnapshot = systemManager.probeHelperModule()
            debugLogText = withContext(Dispatchers.IO) { systemManager.readModuleAndFrameworkLogcat() }
        } finally {
            refreshing = false
        }
    }

    fun refreshNative() {
        if (nativeLoading || refreshing) return
        nativeLoading = true
        scope.launch {
            try {
                nativeDiagnostic = queryNativeDiagnosticState()
            } finally {
                nativeLoading = false
            }
        }
    }

    LaunchedEffect(Unit) { reloadAll() }

    IntegrityPage(
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.diagnostics_title),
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
                            scope.launch { reloadAll() }
                        },
                        enabled = !refreshing && !nativeLoading,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (refreshing) {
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
        item {
            val state = frameworkHook
            val details = mutableListOf<String>()
            state?.version?.takeIf { it.isNotBlank() }?.let {
                details += stringResource(R.string.diagnostics_version_detail, it)
            }
            state?.error?.takeIf { it.isNotBlank() }?.let {
                details += stringResource(R.string.diagnostics_error_detail, it)
            }
            if (state != null && !state.installed && state.error == null) {
                details += stringResource(R.string.diagnostics_framework_missing_detail)
            }
            DiagnosticStatusCard(
                title = stringResource(R.string.diagnostics_framework_title),
                description = stringResource(R.string.diagnostics_framework_desc),
                statusText = when {
                    refreshing && state == null -> stringResource(R.string.diagnostics_status_checking)
                    state?.installed == true -> stringResource(R.string.diagnostics_status_ready)
                    state?.error != null -> stringResource(R.string.diagnostics_status_failed)
                    else -> stringResource(R.string.diagnostics_status_missing)
                },
                statusColor = when {
                    refreshing && state == null -> KaoriosTheme.colorScheme.onSurfaceVariant
                    state?.installed == true -> DiagnosticOk
                    else -> DiagnosticFail
                },
                details = details
            )
        }

        item {
            NativeDiagnosticCard(
                diagnostic = nativeDiagnostic,
                loading = nativeLoading || refreshing,
                onRefresh = {
                    haptic()
                    refreshNative()
                }
            )
        }

        item {
            val helper = helperSnapshot
            val details = mutableListOf<String>()
            val ver = helper?.versionInfo?.version ?: helper?.statusInfo?.moduleVersion
            if (!ver.isNullOrBlank()) {
                val protoVer = helper?.versionInfo?.protocolVersion ?: 1
                val schemaVer = helper?.statusInfo?.schemaVersion
                    ?: helper?.versionInfo?.statusSchemaVersion ?: 1
                details += stringResource(R.string.module_version_label, ver, protoVer, schemaVer)
            }
            helper?.statusInfo?.engines?.forEach { (engName, eng) ->
                details += "$engName: ${eng.status} (gen ${eng.storedGeneration}/${eng.requestedGeneration}/${eng.appliedGeneration})"
            }
            helper?.error?.takeIf { it.isNotBlank() }?.let {
                details += stringResource(R.string.diagnostics_error_detail, it)
            }
            if (helper != null && !helper.rootAvailable) {
                details += stringResource(R.string.module_no_root)
            } else if (helper != null && !helper.installed) {
                details += stringResource(R.string.diagnostics_helper_pending_detail)
            }
            val helperActive = helper?.installed == true &&
                helper.statusInfo?.moduleActive == true &&
                helper.error == null
            val helperDisabled = helper?.installed == true &&
                helper.statusInfo?.moduleActive == false &&
                helper.error == null
            DiagnosticStatusCard(
                title = stringResource(R.string.diagnostics_helper_title),
                description = stringResource(R.string.diagnostics_helper_desc),
                statusText = when {
                    refreshing && helper == null -> stringResource(R.string.diagnostics_status_checking)
                    helperActive -> stringResource(R.string.module_status_active)
                    helperDisabled -> stringResource(R.string.module_status_disabled_marker)
                    helper?.error != null -> stringResource(R.string.module_status_error)
                    else -> stringResource(R.string.module_status_inactive)
                },
                statusColor = when {
                    refreshing && helper == null -> KaoriosTheme.colorScheme.onSurfaceVariant
                    helperActive -> DiagnosticOk
                    helperDisabled -> Color(0xFFE65100)
                    else -> DiagnosticFail
                },
                details = details
            )
        }

        item {
            val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
            val context = androidx.compose.ui.platform.LocalContext.current
            KaoriosCard {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Log theo dõi & Debug",
                            style = KaoriosTheme.typography.titleSmall,
                            color = KaoriosTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    if (!debugLogLoading) {
                                        debugLogLoading = true
                                        scope.launch {
                                            try {
                                                debugLogText = withContext(Dispatchers.IO) {
                                                    systemManager.readModuleAndFrameworkLogcat()
                                                }
                                            } finally {
                                                debugLogLoading = false
                                            }
                                        }
                                    }
                                },
                                enabled = !debugLogLoading && !refreshing
                            ) {
                                Text(if (debugLogLoading) "..." else "Làm mới")
                            }
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(debugLogText))
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.copied_to_clipboard),
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                enabled = debugLogText.isNotBlank()
                            ) {
                                Text("Sao chép")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 100.dp, max = 300.dp)
                            .verticalScroll(rememberScrollState())
                            .background(
                                KaoriosTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp)
                    ) {
                        Text(
                            text = debugLogText.ifBlank { "Chưa có log." },
                            style = KaoriosTheme.typography.bodySmall.copy(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            ),
                            color = KaoriosTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStatusCard(
    title: String,
    description: String,
    statusText: String,
    statusColor: Color,
    details: List<String>
) {
    KaoriosCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = KaoriosTheme.typography.titleSmall,
                color = KaoriosTheme.colorScheme.primary
            )
            Text(
                text = description,
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pif_native_status_label),
                    style = KaoriosTheme.typography.bodyMedium,
                    color = KaoriosTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusColor.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = statusText,
                        style = KaoriosTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            details.forEach { line ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = line,
                    style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal data class FrameworkHookDiagnosticState(
    val version: String? = null,
    val error: String? = null
) {
    val installed: Boolean get() = !version.isNullOrBlank()
}

internal fun queryFrameworkHookDiagnostic(systemManager: SystemManager): FrameworkHookDiagnosticState = try {
    FrameworkHookDiagnosticState(version = systemManager.detectBackend().frameworkVersion)
} catch (t: Throwable) {
    val root = t.cause ?: t
    FrameworkHookDiagnosticState(error = "${root.javaClass.simpleName}: ${root.message.orEmpty()}".trim())
}


/** Xanh ngữ nghĩa cho trạng thái hook sẵn sàng. */
private val DiagnosticOk = Color(0xFF2E7D32)

/** Đỏ ngữ nghĩa cho hook thiếu hoặc lỗi. */
private val DiagnosticFail = Color(0xFFC62828)

internal data class NativeDiagnosticUiState(
    val loading: Boolean = false,
    val stateName: String = "DISABLED",
    val detail: String = "",
    val moduleVersion: String = "",
    val apiVersion: Int = 0,
    val abi: String = "",
    val isReady: Boolean = false,
    val errorSummary: String? = null
)

internal suspend fun queryNativeDiagnosticState(): NativeDiagnosticUiState = withContext(Dispatchers.IO) {
    try {
        val pifClass = Class.forName("android.security.kaorios.PifNative")
        val initMethod = pifClass.getMethod("initialize")
        val statusObj = initMethod.invoke(null)
        if (statusObj != null) {
            val getState = statusObj.javaClass.getMethod("getState")
            val getDetail = statusObj.javaClass.getMethod("getDetail")
            val getModuleVersion = statusObj.javaClass.getMethod("getModuleVersion")
            val getApiVersion = statusObj.javaClass.getMethod("getApiVersion")
            val getAbi = statusObj.javaClass.getMethod("getAbi")
            val isReadyMethod = statusObj.javaClass.getMethod("isReady")

            val stateEnum = getState.invoke(statusObj)?.toString() ?: "INITIALIZATION_FAILED"
            val detail = getDetail.invoke(statusObj)?.toString().orEmpty()
            val modVer = getModuleVersion.invoke(statusObj)?.toString().orEmpty()
            val apiVer = (getApiVersion.invoke(statusObj) as? Int) ?: 0
            val abi = getAbi.invoke(statusObj)?.toString().orEmpty()
            val ready = (isReadyMethod.invoke(statusObj) as? Boolean) ?: false

            NativeDiagnosticUiState(
                loading = false,
                stateName = stateEnum,
                detail = detail,
                moduleVersion = modVer,
                apiVersion = apiVer,
                abi = abi,
                isReady = ready,
                errorSummary = if (!ready && detail.isNotBlank()) detail else null
            )
        } else {
            NativeDiagnosticUiState(
                loading = false,
                stateName = "LOAD_FAILED",
                errorSummary = "Null diagnostic status"
            )
        }
    } catch (_: ClassNotFoundException) {
        NativeDiagnosticUiState(
            loading = false,
            stateName = "MISSING_LIBRARY",
            detail = "PifNative class not found in classpath",
            errorSummary = "Framework native interface not installed"
        )
    } catch (t: Throwable) {
        val root = t.cause ?: t
        NativeDiagnosticUiState(
            loading = false,
            stateName = "INITIALIZATION_FAILED",
            detail = root.message.orEmpty(),
            errorSummary = root.message ?: "Initialization failed"
        )
    }
}

@Composable
internal fun NativeDiagnosticCard(
    diagnostic: NativeDiagnosticUiState?,
    loading: Boolean,
    onRefresh: () -> Unit
) {
    KaoriosCard {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pif_native_panel_title),
                        style = KaoriosTheme.typography.titleSmall,
                        color = KaoriosTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.pif_native_panel_desc),
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
                KaoriosIconButton(
                    onClick = onRefresh,
                    enabled = !loading
                ) {
                    if (loading) {
                        KaoriosProgressIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.pif_native_refresh_btn),
                            tint = KaoriosTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            val stateName = diagnostic?.stateName ?: "DISABLED"
            val isReady = diagnostic?.isReady == true
            val statusColor = when {
                loading -> KaoriosTheme.colorScheme.onSurfaceVariant
                isReady -> Color(0xFF2E7D32)
                stateName == "DISABLED" -> KaoriosTheme.colorScheme.onSurfaceVariant
                else -> Color(0xFFC62828)
            }
            val statusText = when {
                loading -> stringResource(R.string.pif_native_testing)
                stateName == "READY" -> stringResource(R.string.pif_native_status_ready)
                stateName == "DISABLED" -> stringResource(R.string.pif_native_status_disabled)
                stateName == "MISSING_LIBRARY" -> stringResource(R.string.pif_native_status_missing)
                stateName == "LOAD_FAILED" -> stringResource(R.string.pif_native_status_load_failed)
                stateName == "DEPENDENCY_MISSING" -> stringResource(R.string.pif_native_status_dep_missing)
                stateName == "INITIALIZATION_FAILED" -> stringResource(R.string.pif_native_status_init_failed)
                stateName == "INVALID_INPUT" -> stringResource(R.string.pif_native_status_invalid_input)
                stateName == "UNSUPPORTED_ABI" -> stringResource(R.string.pif_native_status_unsupported_abi)
                stateName == "VERSION_MISMATCH" -> stringResource(R.string.pif_native_status_version_mismatch)
                else -> stringResource(R.string.pif_native_status_unknown)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pif_native_status_label),
                    style = KaoriosTheme.typography.bodyMedium,
                    color = KaoriosTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusColor.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = statusText,
                        style = KaoriosTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val modVer = diagnostic?.moduleVersion.orEmpty()
            val apiVer = diagnostic?.apiVersion ?: 0
            val abi = diagnostic?.abi.orEmpty()

            if (modVer.isNotBlank() || abi.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (modVer.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.pif_native_version_label, modVer, apiVer),
                            style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (abi.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.pif_native_abi_label, abi),
                            style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val detail = diagnostic?.detail.orEmpty()
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(KaoriosTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(8.dp)
                ) {
                    Text(
                        text = detail,
                        style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isReady) KaoriosTheme.colorScheme.onSurface else statusColor
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.pif_native_disclaimer),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}
