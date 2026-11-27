package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.data.FrameworkSettingsHelper
import com.kousei.kaorios.data.GamePropPair
import com.kousei.kaorios.data.GamePropsEntry
import com.kousei.kaorios.data.InstalledAppGroups
import com.kousei.kaorios.data.InstalledAppsRepository
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.system.toastGlobalWriteResult
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpoofingToolScreen(systemManager: SystemManager, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()

    var gameEntries by remember { mutableStateOf(listOf<GamePropsEntry>()) }
    var appGroups by remember { mutableStateOf<InstalledAppGroups?>(null) }
    var appPickerVisible by remember { mutableStateOf(false) }
    var appPickerLoading by remember { mutableStateOf(false) }
    var gameDialogVisible by remember { mutableStateOf(false) }
    var gameDialogPackage by remember { mutableStateOf("") }
    var gameDialogProps by remember { mutableStateOf(listOf<GamePropPair>()) }
    val dialogFieldStates = remember { mutableStateMapOf<String, TextFieldValue>() }
    var addPropDialogVisible by remember { mutableStateOf(false) }
    var addPropDraftKey by remember { mutableStateOf("") }
    var sampleDeviceDialogVisible by remember { mutableStateOf(false) }
    var sampleDevices by remember { mutableStateOf(listOf<SampleDeviceTemplate>()) }
    var perAppSpoofMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var gameDialogProfileId by remember { mutableStateOf<String?>(null) }

    var exportUtf8 by remember { mutableStateOf<String?>(null) }

    val compactFieldTextStyle = KaoriosTheme.typography.bodySmall

    val appEntryMap = remember(appGroups) {
        buildMap {
            appGroups?.userApps?.forEach { put(it.packageName.lowercase(), it) }
            appGroups?.systemApps?.forEach { put(it.packageName.lowercase(), it) }
        }
    }
    val visibleGameEntries = remember(gameEntries, appEntryMap) {
        gameEntries.filter { appEntryMap.containsKey(it.packageName.trim().lowercase()) }
    }
    fun appForPackage(packageName: String) = appEntryMap[packageName.trim().lowercase()]

    fun normalizePropKey(input: String): String {
        val noMarks = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        return noMarks
            .uppercase(Locale.ROOT)
            .replace("\\s+".toRegex(), "")
            .replace("[^A-Z0-9_]".toRegex(), "")
    }

    fun mergePropsKeepLast(base: List<GamePropPair>, incoming: List<GamePropPair>): List<GamePropPair> {
        val merged = LinkedHashMap<String, GamePropPair>()
        for (item in base + incoming) {
            val key = normalizePropKey(item.key)
            val value = item.value.trim()
            if (key.isEmpty() || value.isEmpty()) continue
            merged[key] = GamePropPair(key, value)
        }
        return merged.values.toList()
    }

    fun buildDialogRows(source: List<GamePropPair>): List<GamePropPair> {
        return mergePropsKeepLast(emptyList(), source)
    }

    fun normalizeGameEntries(entries: List<GamePropsEntry>): List<GamePropsEntry> {
        val merged = LinkedHashMap<String, GamePropsEntry>()
        for (entry in entries) {
            val pkg = entry.packageName.trim()
            if (pkg.isEmpty()) continue
            val key = pkg.lowercase()
            val cleanProps = mergePropsKeepLast(emptyList(), entry.props)
            val old = merged[key]
            if (old == null) {
                merged[key] = entry.copy(packageName = pkg, props = cleanProps)
            } else {
                merged[key] = old.copy(
                    packageName = pkg,
                    props = mergePropsKeepLast(old.props, cleanProps)
                )
            }
        }
        return merged.values.toList()
    }

    fun filterInstalledGameEntries(entries: List<GamePropsEntry>): List<GamePropsEntry> {
        val normalized = normalizeGameEntries(entries)
        if (appEntryMap.isEmpty()) return normalized
        return normalized.filter { appEntryMap.containsKey(it.packageName.trim().lowercase()) }
    }

    fun saveGameEntriesToFramework(entries: List<GamePropsEntry>): GlobalWriteResult {
        val json = FrameworkSettingsHelper.serializeGamePropsJson(entries)
        return systemManager.putGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, json)
    }

    fun persistGameEntries(updated: List<GamePropsEntry>, showToast: Boolean = true) {
        val previous = gameEntries
        val filtered = filterInstalledGameEntries(updated)
        gameEntries = filtered
        scope.launch {
            val result = withContext(Dispatchers.IO) { saveGameEntriesToFramework(filtered) }
            if (!result.valueWritten) {
                gameEntries = previous
            }
            if (showToast || !result.valueWritten || result.isPartial) {
                context.toastGlobalWriteResult(result)
            }
        }
    }

    fun openGameDialog(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        val current = gameEntries.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
        val rows = buildDialogRows(current?.props ?: emptyList())
        gameDialogPackage = pkg
        gameDialogProps = rows
        gameDialogProfileId = perAppSpoofMap[pkg.lowercase()]
        dialogFieldStates.clear()
        rows.forEach { row ->
            dialogFieldStates[row.key] = TextFieldValue(
                text = row.value,
                selection = TextRange(row.value.length)
            )
        }
        addPropDraftKey = ""
        addPropDialogVisible = false
        sampleDeviceDialogVisible = false
        gameDialogVisible = true
    }

    fun parseSampleDevicesJson(content: String): List<SampleDeviceTemplate> {
        return try {
            val root = JSONObject(content)
            val devices = root.optJSONArray("devices") ?: return emptyList()
            val result = ArrayList<SampleDeviceTemplate>(devices.length())
            for (index in 0 until devices.length()) {
                val item = devices.optJSONObject(index) ?: continue
                val name = item.optString("name", "").trim()
                if (name.isEmpty()) continue
                val id = item.optString("id", "").trim().takeIf { it.isNotEmpty() }
                val props = mutableListOf<GamePropPair>()
                val keys = item.keys()
                while (keys.hasNext()) {
                    val rawKey = keys.next()
                    if (rawKey.equals("name", ignoreCase = true) || rawKey.equals("id", ignoreCase = true)) continue
                    val key = normalizePropKey(rawKey)
                    if (key.isEmpty()) continue
                    val value = item.optString(rawKey, "").trim()
                    if (value.isEmpty()) continue
                    props += GamePropPair(key, value)
                }
                val normalizedProps = mergePropsKeepLast(emptyList(), props)
                if (normalizedProps.isNotEmpty()) {
                    result += SampleDeviceTemplate(name = name, props = normalizedProps, id = id)
                }
            }
            result.sortedBy { it.name.lowercase() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseAutoImportJson(content: String): List<GamePropsEntry> {
        return try {
            val root = JSONObject(content)
            val entries = ArrayList<GamePropsEntry>()
            val packageKeys = root.keys()
            while (packageKeys.hasNext()) {
                val rawPackage = packageKeys.next()
                val packageName = rawPackage.trim()
                if (packageName.isEmpty()) continue

                val rawProps = root.optJSONObject(rawPackage) ?: continue
                val props = ArrayList<GamePropPair>()
                val propKeys = rawProps.keys()
                while (propKeys.hasNext()) {
                    val rawKey = propKeys.next()
                    val key = normalizePropKey(rawKey)
                    if (key.isEmpty()) continue
                    val rawValue = rawProps.opt(rawKey) ?: continue
                    if (rawValue == JSONObject.NULL) continue
                    val value = rawValue.toString().trim()
                    if (value.isEmpty()) continue
                    props += GamePropPair(key, value)
                }

                val normalizedProps = mergePropsKeepLast(emptyList(), props)
                if (normalizedProps.isNotEmpty()) {
                    entries += GamePropsEntry(packageName = packageName, props = normalizedProps)
                }
            }
            normalizeGameEntries(entries)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun openSampleDeviceDialog() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val file = File(context.filesDir, "Toolbox-data/device-model.json")
                if (!file.exists()) {
                    EVOLUTION_X_PROFILES
                } else {
                    val parsed = parseSampleDevicesJson(file.readText(Charsets.UTF_8))
                    if (parsed.isEmpty()) EVOLUTION_X_PROFILES else parsed
                }
            }
            if (loaded.isEmpty()) {
                Toast.makeText(
                    context,
                    context.getString(R.string.fw_sample_device_empty),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            sampleDevices = loaded
            sampleDeviceDialogVisible = true
        }
    }

    fun autoImportFromDataFile() {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val file = File(context.filesDir, "Toolbox-data/app-props.json")
                if (!file.exists()) {
                    return@withContext AutoImportOutcome(
                        entries = emptyList(),
                        parsedCount = 0,
                        loadedGroups = null,
                        isMissingFile = true
                    )
                }

                val parsed = parseAutoImportJson(file.readText(Charsets.UTF_8))
                val existingInstalled = appEntryMap.keys
                val installedPackages: Set<String>
                val loadedGroups: InstalledAppGroups?
                if (existingInstalled.isNotEmpty()) {
                    installedPackages = existingInstalled.toSet()
                    loadedGroups = null
                } else {
                    val loaded = InstalledAppsRepository.getInstalledApps(
                        context = context,
                        forceRefresh = false
                    )
                    installedPackages = buildSet {
                        loaded.userApps.forEach { add(it.packageName.trim().lowercase()) }
                        loaded.systemApps.forEach { add(it.packageName.trim().lowercase()) }
                    }
                    loadedGroups = loaded
                }

                val filtered = parsed.filter { entry ->
                    installedPackages.contains(entry.packageName.trim().lowercase())
                }
                AutoImportOutcome(
                    entries = filtered,
                    parsedCount = parsed.size,
                    loadedGroups = loadedGroups,
                    isMissingFile = false
                )
            }

            outcome.loadedGroups?.let { appGroups = it }

            if (outcome.isMissingFile) {
                Toast.makeText(
                    context,
                    context.getString(R.string.fw_auto_import_file_missing),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            if (outcome.parsedCount == 0) {
                Toast.makeText(
                    context,
                    context.getString(R.string.fw_auto_import_empty),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            if (outcome.entries.isEmpty()) {
                Toast.makeText(
                    context,
                    context.getString(R.string.fw_auto_import_no_match),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val previous = gameEntries
            val existingPackages = previous.map { it.packageName.trim().lowercase() }.toSet()
            val merged = previous + outcome.entries.filter {
                !existingPackages.contains(it.packageName.trim().lowercase())
            }
            gameEntries = merged
            val applyResult = withContext(Dispatchers.IO) { saveGameEntriesToFramework(merged) }
            if (applyResult.success) {
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.fw_auto_import_result,
                        outcome.entries.size,
                        outcome.parsedCount
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                if (!applyResult.valueWritten) {
                    gameEntries = previous
                }
                context.toastGlobalWriteResult(applyResult)
            }
        }
    }

    fun applySampleDevice(template: SampleDeviceTemplate) {
        val rows = buildDialogRows(template.props)
        gameDialogProps = rows
        gameDialogProfileId = template.id
        dialogFieldStates.clear()
        rows.forEach { row ->
            dialogFieldStates[row.key] = TextFieldValue(
                text = row.value,
                selection = TextRange(row.value.length)
            )
        }
        sampleDeviceDialogVisible = false
    }

    fun addPropToDialog() {
        val key = normalizePropKey(addPropDraftKey)
        if (key.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.fw_prop_key_required), Toast.LENGTH_SHORT).show()
            return
        }
        if (gameDialogProps.any { it.key.equals(key, ignoreCase = true) }) {
            Toast.makeText(context, context.getString(R.string.fw_prop_key_exists), Toast.LENGTH_SHORT).show()
            return
        }
        gameDialogProps = gameDialogProps + GamePropPair(key = key, value = "")
        dialogFieldStates[key] = TextFieldValue(text = "", selection = TextRange.Zero)
        addPropDraftKey = ""
        addPropDialogVisible = false
    }

    fun removeDialogProp(index: Int) {
        if (index !in gameDialogProps.indices) return
        val key = gameDialogProps[index].key
        val list = gameDialogProps.toMutableList()
        list.removeAt(index)
        gameDialogProps = list
        dialogFieldStates.remove(key)
    }

    fun saveGameDialog() {
        val pkg = gameDialogPackage.trim()
        if (pkg.isEmpty()) return

        val cleanProps = mergePropsKeepLast(
            emptyList(),
            gameDialogProps.map { row ->
                row.copy(value = dialogFieldStates[row.key]?.text.orEmpty())
            }
        )
        if (cleanProps.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.fw_props_required), Toast.LENGTH_SHORT).show()
            return
        }

        val updated = gameEntries
            .filterNot { it.packageName.equals(pkg, ignoreCase = true) } +
            GamePropsEntry(pkg, cleanProps)
        persistGameEntries(updated)

        val currentProfileId = gameDialogProfileId
        if (!currentProfileId.isNullOrBlank()) {
            val updatedSpoofMap = perAppSpoofMap.toMutableMap()
            updatedSpoofMap[pkg.lowercase()] = currentProfileId
            perAppSpoofMap = updatedSpoofMap
            scope.launch(Dispatchers.IO) {
                val serialized = FrameworkSettingsHelper.serializePerAppSpoof(updatedSpoofMap)
                systemManager.putSecureString(KaoriosFramework.PER_APPS_DEVICE_SPOOF, serialized)
                systemManager.putSecureString(KaoriosFramework.PER_APPS_DEVICE_SPOOF_ENABLED, "1")
            }
        }

        gameDialogVisible = false
        addPropDialogVisible = false
        addPropDraftKey = ""
        sampleDeviceDialogVisible = false
        dialogFieldStates.clear()
        gameDialogProfileId = null
    }

    fun removeGameEntry(packageName: String) {
        val updated = gameEntries.filterNot { it.packageName.equals(packageName, ignoreCase = true) }
        persistGameEntries(updated, showToast = false)
        val pkgKey = packageName.trim().lowercase()
        if (perAppSpoofMap.containsKey(pkgKey)) {
            val updatedSpoofMap = perAppSpoofMap.toMutableMap().apply { remove(pkgKey) }
            perAppSpoofMap = updatedSpoofMap
            scope.launch(Dispatchers.IO) {
                val serialized = FrameworkSettingsHelper.serializePerAppSpoof(updatedSpoofMap)
                systemManager.putSecureString(KaoriosFramework.PER_APPS_DEVICE_SPOOF, serialized)
            }
        }
    }

    fun loadFromSettings() {
        scope.launch {
            val (loadedJson, loadedSpoofRaw) = withContext(Dispatchers.IO) {
                val json = systemManager.getGlobalString(KaoriosFramework.KAORIOS_GAMEPROPS_JSON, "") ?: ""
                val spoofRaw = systemManager.getSecureString(KaoriosFramework.PER_APPS_DEVICE_SPOOF, "") ?: ""
                Pair(json, spoofRaw)
            }
            val parsed = withContext(Dispatchers.Default) {
                FrameworkSettingsHelper.parseGamePropsJson(loadedJson)
            }
            perAppSpoofMap = FrameworkSettingsHelper.parsePerAppSpoof(loadedSpoofRaw)
            gameEntries = filterInstalledGameEntries(parsed)
        }
    }

    fun loadAppList(forceRefresh: Boolean = false) {
        scope.launch {
            appPickerLoading = true
            val loaded = InstalledAppsRepository.getInstalledApps(
                context = context,
                forceRefresh = forceRefresh
            )
            appGroups = loaded
            appPickerLoading = false
            gameEntries = filterInstalledGameEntries(gameEntries)

        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val text = exportUtf8 ?: return@rememberLauncherForActivityResult
        exportUtf8 = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    OutputStreamWriter(os, Charsets.UTF_8).use { it.write(text) }
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, context.getString(R.string.fw_export_ok), Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, context.getString(R.string.fw_export_fail), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    var importConsumer by remember { mutableStateOf<(suspend (String) -> GlobalWriteResult)?>(null) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val consumer = importConsumer ?: return@rememberLauncherForActivityResult
        importConsumer = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val content = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        BufferedReader(InputStreamReader(ins, Charsets.UTF_8)).readText()
                    } ?: ""
                }
                val result = consumer(content)
                context.toastGlobalWriteResult(result)
            } catch (_: Exception) {
                Toast.makeText(context, context.getString(R.string.fw_import_fail), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun startExport(name: String, body: String) {
        val sdf = java.text.SimpleDateFormat("HHmm_ddMMyyyy", java.util.Locale.getDefault())
        val timestamp = sdf.format(java.util.Date())
        val dotIndex = name.lastIndexOf('.')
        val finalName = if (dotIndex != -1) {
            "${name.substring(0, dotIndex)}_$timestamp${name.substring(dotIndex)}"
        } else {
            "${name}_$timestamp"
        }
        exportUtf8 = body
        exportLauncher.launch(finalName)
    }

    fun startImport(handler: suspend (String) -> GlobalWriteResult) {
        importConsumer = handler
        importLauncher.launch("*/*")
    }

    LaunchedEffect(Unit) {
        loadFromSettings()
        loadAppList(forceRefresh = false)
    }

    KaoriosScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.spoofing_app),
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
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                KaoriosCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.fw_gameprops_json_title),
                            style = KaoriosTheme.typography.titleSmall,
                            color = KaoriosTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.fw_gameprops_json_desc_short),
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    startExport(
                                        "gameprops.json",
                                        FrameworkSettingsHelper.serializeGamePropsJson(gameEntries)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Upload, null, Modifier.padding(end = 6.dp))
                                OneLineButtonText(stringResource(R.string.fw_export))
                            }
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    startImport { text ->
                                        val parsed = FrameworkSettingsHelper.tryParseGamePropsJson(text)
                                            ?: return@startImport GlobalWriteResult(success = false, suggestFallback = false)
                                        val previous = gameEntries
                                        val filtered = filterInstalledGameEntries(parsed)
                                        gameEntries = filtered
                                        val result = withContext(Dispatchers.IO) {
                                            saveGameEntriesToFramework(filtered)
                                        }
                                        if (!result.valueWritten) {
                                            gameEntries = previous
                                        }
                                        result
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Download, null, Modifier.padding(end = 6.dp))
                                OneLineButtonText(stringResource(R.string.fw_import))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    appPickerVisible = true
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp))
                                OneLineButtonText(stringResource(R.string.fw_pick_from_apps))
                            }
                            KaoriosOutlinedButton(
                                onClick = {
                                    haptic()
                                    loadFromSettings()
                                    loadAppList(forceRefresh = true)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Refresh, null, Modifier.padding(end = 6.dp))
                                OneLineButtonText(stringResource(R.string.fw_reload_apps))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        KaoriosOutlinedButton(
                            onClick = {
                                haptic()
                                autoImportFromDataFile()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.padding(end = 6.dp))
                            OneLineButtonText(stringResource(R.string.fw_auto_import))
                        }
                    }
                }
            }

            if (appPickerLoading) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        KaoriosProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                }
            } else if (visibleGameEntries.isEmpty()) {
                item {
                    KaoriosCard {
                        Text(
                            text = stringResource(R.string.fw_gameprops_empty_hint),
                            style = KaoriosTheme.typography.bodyMedium,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            items(
                items = visibleGameEntries,
                key = { "game:${it.packageName.lowercase()}" }
            ) { entry ->
                val appInfo = appForPackage(entry.packageName)
                val appIcon = appInfo?.appIcon
                val appLabel = appInfo?.appLabel?.takeIf { it.isNotBlank() } ?: entry.packageName

                KaoriosCard(
                    modifier = Modifier.clickable { openGameDialog(entry.packageName) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (appIcon != null) {
                            AsyncImage(
                                model = appIcon,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Apps,
                                contentDescription = null,
                                tint = KaoriosTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.size(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = appLabel,
                                    style = KaoriosTheme.typography.titleSmall,
                                    color = KaoriosTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                val profileId = perAppSpoofMap[entry.packageName.lowercase()]
                                if (profileId != null) {
                                    Spacer(Modifier.width(6.dp))
                                    ProfileBadge(profileId = profileId)
                                }
                            }
                            Text(
                                text = entry.packageName,
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = stringResource(R.string.fw_props_count, entry.props.size),
                            style = KaoriosTheme.typography.labelMedium,
                            color = KaoriosTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        KaoriosIconButton(onClick = {
                            haptic()
                            removeGameEntry(entry.packageName)
                        }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.fw_remove_package)
                            )
                        }
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(64.dp))
            }
        }
    }

    if (appPickerVisible) {
        AppPickerDialog(
            appGroups = appGroups,
            isLoading = appPickerLoading,
            onRefresh = { loadAppList(forceRefresh = true) },
            onDismiss = { appPickerVisible = false },
            onSelect = { selected ->
                appPickerVisible = false
                openGameDialog(selected.packageName)
            }
        )
    }

    if (gameDialogVisible) {
        val appInfo = appForPackage(gameDialogPackage)
        val appIcon = appInfo?.appIcon
        val appLabel = appInfo?.appLabel?.takeIf { it.isNotBlank() } ?: gameDialogPackage

        KaoriosDialog(
            onDismissRequest = {
                gameDialogVisible = false
                addPropDialogVisible = false
                addPropDraftKey = ""
                sampleDeviceDialogVisible = false
                dialogFieldStates.clear()
                gameDialogProfileId = null
            },
            title = {
                Text(
                    text = stringResource(R.string.fw_gameprops_edit_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (appIcon != null) {
                            AsyncImage(
                                model = appIcon,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Apps,
                                contentDescription = null,
                                tint = KaoriosTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.size(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = appLabel,
                                    style = KaoriosTheme.typography.titleSmall,
                                    color = KaoriosTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (gameDialogProfileId != null) {
                                    Spacer(Modifier.width(6.dp))
                                    ProfileBadge(profileId = gameDialogProfileId!!)
                                }
                            }
                            Text(
                                text = gameDialogPackage,
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            ,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (gameDialogProps.isEmpty()) {
                            Text(
                                text = stringResource(R.string.fw_props_empty_hint),
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        gameDialogProps.forEachIndexed { index, prop ->
                            val fieldValue = dialogFieldStates[prop.key]
                                ?: TextFieldValue(
                                    text = prop.value,
                                    selection = TextRange(prop.value.length)
                                ).also { dialogFieldStates[prop.key] = it }
                            KaoriosTextField(
                                value = fieldValue,
                                onValueChange = { newValue ->
                                    dialogFieldStates[prop.key] = newValue
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = compactFieldTextStyle,
                                label = {
                                    Text(
                                        text = prop.key,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                maxLines = 1,
                                trailingIcon = {
                                    KaoriosIconButton(onClick = {
                                        haptic()
                                        removeDialogProp(index)
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.fw_remove_package)
                                        )
                                    }
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        KaoriosOutlinedButton(
                            onClick = {
                                haptic()
                                addPropDraftKey = ""
                                addPropDialogVisible = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp))
                            OneLineButtonText(stringResource(R.string.fw_add_prop))
                        }
                        KaoriosOutlinedButton(
                            onClick = {
                                haptic()
                                openSampleDeviceDialog()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp))
                            OneLineButtonText(stringResource(R.string.fw_sample_device))
                        }
                    }
                }
            },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    saveGameDialog()
                }) {
                    OneLineButtonText(stringResource(R.string.fw_save_button))
                }
            },
            dismissButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    gameDialogVisible = false
                    addPropDialogVisible = false
                    addPropDraftKey = ""
                    sampleDeviceDialogVisible = false
                    dialogFieldStates.clear()
                    gameDialogProfileId = null
                }) {
                    OneLineButtonText(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (addPropDialogVisible) {
        KaoriosDialog(
            onDismissRequest = {
                addPropDialogVisible = false
                addPropDraftKey = ""
            },
            title = {
                Text(
                    text = stringResource(R.string.fw_add_prop_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column {
                    KaoriosTextField(
                        value = addPropDraftKey,
                        onValueChange = { addPropDraftKey = normalizePropKey(it) },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = compactFieldTextStyle,
                        label = {
                            Text(
                                text = stringResource(R.string.fw_prop_key),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.fw_prop_key_hint),
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    addPropToDialog()
                }) {
                    OneLineButtonText(stringResource(R.string.fw_add_prop))
                }
            },
            dismissButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    addPropDialogVisible = false
                    addPropDraftKey = ""
                }) {
                    OneLineButtonText(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (sampleDeviceDialogVisible) {
        KaoriosDialog(
        scrollableText = false,
            onDismissRequest = { sampleDeviceDialogVisible = false },
            title = {
                Text(
                    text = stringResource(R.string.fw_sample_device_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        ,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(sampleDevices) { _, template ->
                        KaoriosOutlinedButton(
                            onClick = {
                                haptic()
                                applySampleDevice(template)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = template.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (template.id != null) {
                                    Spacer(Modifier.width(8.dp))
                                    ProfileBadge(profileId = template.id)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    sampleDeviceDialogVisible = false
                }) {
                    OneLineButtonText(stringResource(R.string.close))
                }
            }
        )
    }
}

private data class SampleDeviceTemplate(
    val name: String,
    val props: List<GamePropPair>,
    val id: String? = null
)

@Composable
private fun ProfileBadge(profileId: String) {
    Text(
        text = profileId,
        style = KaoriosTheme.typography.labelSmall,
        color = KaoriosTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(KaoriosTheme.colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        maxLines = 1
    )
}

private val EVOLUTION_X_PROFILES: List<SampleDeviceTemplate> = listOf(
    SampleDeviceTemplate(
        name = "Black Shark 4",
        id = "BS4C",
        props = listOf(
            GamePropPair("BRAND", "Black Shark"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "2SM-X706B"),
            GamePropPair("DEVICE", "2SM-X706B"),
            GamePropPair("PRODUCT", "2SM-X706B"),
            GamePropPair("FINGERPRINT", "BlackShark/PRS-H0/Black Shark 4:13/TQ3A.230805.001/20230315:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "POCO F5",
        id = "F5",
        props = listOf(
            GamePropPair("BRAND", "POCO"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "23049PCD8G"),
            GamePropPair("DEVICE", "marble"),
            GamePropPair("PRODUCT", "marble"),
            GamePropPair("FINGERPRINT", "POCO/marble_global/marble:15/AQ3A.250226.002/OS3.0.3.0.VMRMIXM:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Samsung Galaxy S25 Ultra",
        id = "S25U",
        props = listOf(
            GamePropPair("BRAND", "samsung"),
            GamePropPair("MANUFACTURER", "samsung"),
            GamePropPair("MODEL", "SM-S938B"),
            GamePropPair("DEVICE", "pa3q"),
            GamePropPair("PRODUCT", "pa3qxxx"),
            GamePropPair("FINGERPRINT", "samsung/pa3qxxx/pa3q:15/AP3A.240905.015.A2/S938BXXU9CZDP:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Samsung Galaxy Z Fold 5",
        id = "GZF5",
        props = listOf(
            GamePropPair("BRAND", "samsung"),
            GamePropPair("MANUFACTURER", "samsung"),
            GamePropPair("MODEL", "SM-F9460"),
            GamePropPair("DEVICE", "q2q"),
            GamePropPair("PRODUCT", "q2qxxx"),
            GamePropPair("FINGERPRINT", "samsung/q2qzh/q2q:15/UP1A.231005.007/F946BXXU1BWK4:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Honor Magic V2 RSR",
        id = "HMV2R",
        props = listOf(
            GamePropPair("BRAND", "HONOR"),
            GamePropPair("MANUFACTURER", "HONOR"),
            GamePropPair("MODEL", "VER-N49DP"),
            GamePropPair("DEVICE", "VER"),
            GamePropPair("PRODUCT", "VER-N49DP"),
            GamePropPair("FINGERPRINT", "HONOR/VER-N49DP/VER:13/ENG.20240918.123456:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Lenovo Legion Y700",
        id = "LY70023",
        props = listOf(
            GamePropPair("BRAND", "Lenovo"),
            GamePropPair("MANUFACTURER", "lenovo"),
            GamePropPair("MODEL", "Lenovo TB-9707F"),
            GamePropPair("DEVICE", "TB-9707F"),
            GamePropPair("PRODUCT", "TB-9707F"),
            GamePropPair("FINGERPRINT", "Lenovo/TB-9707F_PRC/TB-9707F:13/TKQ1.221013.002/15.0.342_231018:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Xiaomi 11T Pro",
        id = "MI11TP",
        props = listOf(
            GamePropPair("BRAND", "Xiaomi"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "2107113SG"),
            GamePropPair("DEVICE", "vili"),
            GamePropPair("PRODUCT", "vili"),
            GamePropPair("FINGERPRINT", "Xiaomi/vili_global/vili:14/UKQ1.231207.002/V816.0.22.0.UKDMIXM:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Xiaomi 13",
        id = "MI13",
        props = listOf(
            GamePropPair("BRAND", "Xiaomi"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "2211133G"),
            GamePropPair("DEVICE", "fuxi"),
            GamePropPair("PRODUCT", "fuxi"),
            GamePropPair("FINGERPRINT", "Xiaomi/fuxi_global/fuxi:14/UKQ1.230804.001/V816.0.3.0.UMCMIXM:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Xiaomi 13 Pro",
        id = "MI13P",
        props = listOf(
            GamePropPair("BRAND", "Xiaomi"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "2210132G"),
            GamePropPair("DEVICE", "nuwa"),
            GamePropPair("PRODUCT", "nuwa"),
            GamePropPair("FINGERPRINT", "Xiaomi/nuwa_global/nuwa:13/TKQ1.221114.001/OS2.0.100.0.VMBMIXM:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Xiaomi 14 Pro",
        id = "MI14P",
        props = listOf(
            GamePropPair("BRAND", "Xiaomi"),
            GamePropPair("MANUFACTURER", "Xiaomi"),
            GamePropPair("MODEL", "23116PN5BC"),
            GamePropPair("DEVICE", "shennong"),
            GamePropPair("PRODUCT", "shennong"),
            GamePropPair("FINGERPRINT", "Xiaomi/shennong/shennong:15/AQ3A.240627.003/OS2.0.202.0.VNBCNXM:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "OnePlus 12",
        id = "OP12",
        props = listOf(
            GamePropPair("BRAND", "OnePlus"),
            GamePropPair("MANUFACTURER", "OnePlus"),
            GamePropPair("MODEL", "CPH2581"),
            GamePropPair("DEVICE", "OP594DL1"),
            GamePropPair("PRODUCT", "OP594DL1"),
            GamePropPair("FINGERPRINT", "OnePlus/OP594DL1/OP594DL1:14/UKQ1.230917.001/1702951307528:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "OnePlus 13",
        id = "OP13",
        props = listOf(
            GamePropPair("BRAND", "OnePlus"),
            GamePropPair("MANUFACTURER", "OnePlus"),
            GamePropPair("MODEL", "PJZ110"),
            GamePropPair("DEVICE", "OP5D0DL1"),
            GamePropPair("PRODUCT", "PJZ110"),
            GamePropPair("FINGERPRINT", "OnePlus/PJZ110/OP5D0DL1:15/AP3A.240617.008/V.1bd19a1-1-2:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Pixel 11 Pro XL",
        id = "PXL11PXL",
        props = listOf(
            GamePropPair("BRAND", "google"),
            GamePropPair("MANUFACTURER", "Google"),
            GamePropPair("MODEL", "Pixel 11 Pro XL"),
            GamePropPair("DEVICE", "kodiak"),
            GamePropPair("PRODUCT", "kodiak"),
            GamePropPair("FINGERPRINT", "google/kodiak/kodiak:17/CD1A.260714.001.A9/15938155:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "RedMagic 9 Pro",
        id = "RM9P",
        props = listOf(
            GamePropPair("BRAND", "nubia"),
            GamePropPair("MANUFACTURER", "ZTE"),
            GamePropPair("MODEL", "NX769J"),
            GamePropPair("DEVICE", "NX769J"),
            GamePropPair("PRODUCT", "NX769J"),
            GamePropPair("FINGERPRINT", "nubia/NX769J/NX769J:14/UKQ1.230917.001/20240813.173312:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "RedMagic 10 Pro",
        id = "RM10P",
        props = listOf(
            GamePropPair("BRAND", "nubia"),
            GamePropPair("MANUFACTURER", "ZTE"),
            GamePropPair("MODEL", "NX789J"),
            GamePropPair("DEVICE", "NX789J"),
            GamePropPair("PRODUCT", "NX789J"),
            GamePropPair("FINGERPRINT", "nubia/NX789J-UN/NX789J:15/AQ3A.240812.002/20241212.194919:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "Realme GT 7 Pro",
        id = "RM15P5G",
        props = listOf(
            GamePropPair("BRAND", "realme"),
            GamePropPair("MANUFACTURER", "realme"),
            GamePropPair("MODEL", "RMX5101"),
            GamePropPair("DEVICE", "RE60B4L1"),
            GamePropPair("PRODUCT", "RMX5101"),
            GamePropPair("FINGERPRINT", "realme/RMX5101IN/RE60B4L1:15/AP3A.240617.008/V.R4T2.26cec0e-80bb4e-80b757:user/release-keys")
        )
    ),
    SampleDeviceTemplate(
        name = "ASUS ROG Phone 9 Pro",
        id = "ROG9P",
        props = listOf(
            GamePropPair("BRAND", "asus"),
            GamePropPair("MANUFACTURER", "asus"),
            GamePropPair("MODEL", "ASUSAI2501"),
            GamePropPair("DEVICE", "ASUSAI2501"),
            GamePropPair("PRODUCT", "ASUSAI2501"),
            GamePropPair("FINGERPRINT", "asus/WWAI2501/ASUSAI2501:15/AQ3A.240829.003/35.1810.1810.346-0:user/release-keys")
        )
    )
)

private data class AutoImportOutcome(
    val entries: List<GamePropsEntry>,
    val parsedCount: Int,
    val loadedGroups: InstalledAppGroups?,
    val isMissingFile: Boolean
)

@Composable
private fun OneLineButtonText(value: String) {
    Text(
        text = value,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
