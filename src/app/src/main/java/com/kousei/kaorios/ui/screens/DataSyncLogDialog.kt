package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.data.IntegrityDataAutoSync
import com.kousei.kaorios.data.ToolboxSyncResult
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.liquid.KaoriosDialog
import com.kousei.kaorios.ui.liquid.KaoriosTextButton
import com.kousei.kaorios.data.toolboxSyncMessage
import kotlinx.coroutines.CancellationException

@Composable
internal fun DataSyncLogDialog(systemManager: SystemManager, onDismiss: () -> Unit, onSuccess: () -> Unit = {}) {
    val context = LocalContext.current
    var running by remember { mutableStateOf(true) }
    var lines by remember { mutableStateOf(listOf(context.getString(R.string.downloading_data))) }
    LaunchedEffect(Unit) {
        try {
            val result = IntegrityDataAutoSync.executeManualSync(context, systemManager,
                onProgress = { line -> lines = (lines + line).takeLast(200) })
            lines = lines + context.toolboxSyncMessage(result)
            if (result is ToolboxSyncResult.Success) onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lines = lines + (e.message ?: "Error")
        } finally {
            running = false
        }
    }
    KaoriosDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = { Text(stringResource(R.string.sync_data_title)) },
        text = {
            Column {
                if (running) CircularProgressIndicator()
                Text(lines.joinToString("\n"), modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()))
            }
        },
        confirmButton = {
            if (!running) KaoriosTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}
