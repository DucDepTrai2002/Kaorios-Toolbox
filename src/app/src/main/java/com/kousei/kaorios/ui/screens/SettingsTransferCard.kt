package com.kousei.kaorios.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kousei.kaorios.R
import com.kousei.kaorios.data.SettingsTransfer
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsTransferCard(systemManager: SystemManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val global = SettingsTransfer.globalKeys.mapNotNull { key -> systemManager.getGlobalString(key, null)?.let { key to it } }.toMap()
                    val secure = SettingsTransfer.secureKeys.mapNotNull { key -> systemManager.getSecureString(key, null)?.let { key to it } }.toMap()
                    val raw = SettingsTransfer.encode(global, secure)
                    checkNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(raw) }
                    context.getString(R.string.settings_export_done)
                }.getOrElse { context.getString(R.string.settings_transfer_failed) }
            }
            busy = false
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = checkNotNull(context.contentResolver.openInputStream(uri)).bufferedReader(Charsets.UTF_8).use { reader ->
                        val buffer = CharArray(2_000_001)
                        var size = 0
                        while (size < buffer.size) {
                            val count = reader.read(buffer, size, buffer.size - size)
                            if (count == -1) break
                            size += count
                        }
                        require(size <= 2_000_000)
                        String(buffer, 0, size)
                    }
                    val (global, secure) = SettingsTransfer.decode(raw)
                    var failed = 0
                    global.forEach { (key, value) -> if (!systemManager.putGlobalString(key, value).success) failed++ }
                    secure.forEach { (key, value) -> if (!systemManager.putSecureString(key, value).success) failed++ }
                    if (failed == 0) context.getString(R.string.settings_import_done)
                    else context.getString(R.string.settings_import_partial, failed)
                }.getOrElse { context.getString(R.string.settings_transfer_failed) }
            }
            busy = false
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    Column {
        Text(stringResource(R.string.settings_transfer_desc))
        KaoriosOutlinedButton(enabled = !busy, onClick = { export.launch("settings.json") }) {
            Text(stringResource(R.string.settings_export))
        }
        KaoriosOutlinedButton(enabled = !busy, onClick = { importLauncher.launch("application/json") }) {
            Text(stringResource(R.string.settings_import))
        }
    }
}
