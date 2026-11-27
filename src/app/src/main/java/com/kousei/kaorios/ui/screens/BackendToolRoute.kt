package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.system.ToolboxBackend
import com.kousei.kaorios.ui.components.*
import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor

/** Also guards restored navigation entries, before unsupported screens run any effects. */
@Composable
internal fun BackendToolRoute(
    backend: ToolboxBackend,
    route: String,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenModuleControl: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (backend.supportsRoute(route)) content()
    else BackendUnavailableScreen(backend, onRefresh, onBack, onOpenModuleControl)
}

@Composable
private fun BackendUnavailableScreen(
    backend: ToolboxBackend,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenModuleControl: (() -> Unit)? = null
) {
    KaoriosScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.backend_rom_title),
                systemInsets = true,
                navigationIcon = {
                    KaoriosIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.navigate_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            KaoriosCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Kaorios Framework", style = KaoriosTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (backend.hasFramework) stringResource(R.string.backend_connected, backend.frameworkVersion.orEmpty())
                        else stringResource(R.string.backend_not_connected)
                    )
                    Text(
                        text = stringResource(R.string.module_status_title) + ": " + when {
                            backend.helperActive && backend.hasHelper ->
                                "${stringResource(R.string.module_status_active)} (${backend.helperVersion.orEmpty()})"
                            backend.hasHelper ->
                                "${stringResource(R.string.module_status_disabled_marker)} (${backend.helperVersion.orEmpty()})"
                            else -> stringResource(R.string.module_status_inactive)
                        }
                    )
                    Text(stringResource(R.string.backend_required))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KaoriosTextButton(text = stringResource(R.string.retry), onClick = onRefresh)
                        if (onOpenModuleControl != null) {
                            KaoriosTextButton(text = stringResource(R.string.module_action_open_control), onClick = onOpenModuleControl)
                        }
                        KaoriosTextButton(text = stringResource(R.string.navigate_back), onClick = onBack)
                    }
                }
            }
        }
    }
}
