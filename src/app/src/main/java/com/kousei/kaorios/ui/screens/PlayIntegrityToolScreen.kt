package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.net.Uri
import android.widget.Toast
import com.kousei.kaorios.data.KeyboxStatusRepository
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.foundation.layout.Box
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosSwitch
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.data.FrameworkSettingsHelper
import com.kousei.kaorios.data.IntegrityApplyHelper
import com.kousei.kaorios.data.KeyboxSummaryResult
import com.kousei.kaorios.data.IntegrityAutoUpdatePreferences
import com.kousei.kaorios.data.InstalledAppGroups
import com.kousei.kaorios.data.InstalledAppsRepository
import com.kousei.kaorios.data.SecurityPatchFormatter
import com.kousei.kaorios.data.TrickyPackageLine
import com.kousei.kaorios.data.TrickyPackageMode
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.data.KeyboxFailure
import com.kousei.kaorios.data.keyboxErrorMessage
import com.kousei.kaorios.system.toastGlobalWriteResult
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayIntegrityToolScreen(systemManager: SystemManager, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()
    val integrityPrefs = remember(context) { IntegrityAutoUpdatePreferences(context) }

    var integritySettingsVisible by remember { mutableStateOf(false) }
    var syncLogVisible by remember { mutableStateOf(false) }
    var autoPrefsTick by remember { mutableStateOf(0) }
    val autoPif = remember(autoPrefsTick) { integrityPrefs.autoUpdatePif }
    val autoKeybox = remember(autoPrefsTick) { integrityPrefs.autoUpdateKeybox }
    val autoPatch = remember(autoPrefsTick) { integrityPrefs.autoUpdateSecurityPatch }

    var pifConfig by remember { mutableStateOf("") }
    var pifPresetsDialogVisible by remember { mutableStateOf(false) }
    var keyboxXml by remember { mutableStateOf("") }
    var keyboxProfile by remember { mutableStateOf("hw") }
    val keyboxWriteMutex = remember { Mutex() }
    var keyboxPickerDialogVisible by remember { mutableStateOf(false) }
    var rkpKeyboxDialogVisible by remember { mutableStateOf(false) }
    var securityPatch by remember { mutableStateOf("") }
    var packageLines by remember { mutableStateOf(listOf<TrickyPackageLine>()) }
    var alwaysStrong by remember { mutableStateOf(true) }

    var appGroups by remember { mutableStateOf<InstalledAppGroups?>(null) }
    var appPickerVisible by remember { mutableStateOf(false) }
    var appPickerLoading by remember { mutableStateOf(false) }

    var trickyDialogVisible by remember { mutableStateOf(false) }
    var trickyDialogPackage by remember { mutableStateOf("") }
    var trickyDialogMode by remember { mutableStateOf(TrickyPackageMode.AUTO) }
    var trickyDialogUsePif by remember { mutableStateOf(false) }

    var exportUtf8 by remember { mutableStateOf<String?>(null) }

    val appEntryMap = remember(appGroups) {
        buildMap {
            appGroups?.userApps?.forEach { put(it.packageName.lowercase(), it) }
            appGroups?.systemApps?.forEach { put(it.packageName.lowercase(), it) }
        }
    }
    val visiblePackageLines = remember(packageLines, appEntryMap) {
        val normalized = FrameworkSettingsHelper.normalizeTrickyPackageLines(packageLines)
        if (appEntryMap.isEmpty()) normalized
        else normalized.filter { appEntryMap.containsKey(it.packageName.trim().lowercase()) }
    }

    fun appForPackage(packageName: String) = appEntryMap[packageName.trim().lowercase()]

    fun modeLabel(mode: TrickyPackageMode): String {
        return when (mode) {
            TrickyPackageMode.AUTO -> context.getString(R.string.fw_mode_auto)
            TrickyPackageMode.LEAF_HACK -> context.getString(R.string.fw_mode_leaf)
            TrickyPackageMode.GENERATE -> context.getString(R.string.fw_mode_gen)
            TrickyPackageMode.SKIP -> context.getString(R.string.fw_mode_skip)
        }
    }

    fun filterInstalledTargetLines(lines: List<TrickyPackageLine>): List<TrickyPackageLine> {
        val normalized = FrameworkSettingsHelper.normalizeTrickyPackageLines(lines)
        if (appEntryMap.isEmpty()) return normalized
        return normalized.filter { appEntryMap.containsKey(it.packageName.trim().lowercase()) }
    }

    fun saveIntegrityField(key: String, value: String): GlobalWriteResult {
        return IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(systemManager, key, value)
    }

    fun saveTargetsToFramework(lines: List<TrickyPackageLine>): GlobalWriteResult {
        val targetText = FrameworkSettingsHelper.serializeTargetLines(lines)
        return systemManager.putGlobalString(KaoriosFramework.KAORIOS_TARGET_TXT, targetText)
    }

    fun showSaveToast(result: GlobalWriteResult) {
        context.toastGlobalWriteResult(result)
    }

    fun savePifConfig() {
        pifConfig = FrameworkSettingsHelper.normalizePifConfig(pifConfig)
        scope.launch {
            val pifMap = FrameworkSettingsHelper.parsePifConfigToMap(pifConfig)
            val patchInPif = pifMap["SECURITY_PATCH"] ?: pifMap["*.security_patch"]
            val patchToSave = if (!patchInPif.isNullOrBlank()) {
                patchInPif
            } else if (securityPatch.isNotBlank()) {
                securityPatch
            } else null

            val ok = withContext(Dispatchers.IO) {
                val patchResult = if (!patchToSave.isNullOrBlank()) {
                    saveIntegrityField(KaoriosFramework.KAORIOS_SECURITY_PATCH, patchToSave)
                } else GlobalWriteResult(success = true, suggestFallback = false)
                patchResult.combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_PIF_CONFIG, pifConfig))
            }
            if (ok.valueWritten && !patchInPif.isNullOrBlank()) {
                securityPatch = patchInPif
            }
            showSaveToast(ok)
        }
    }

    fun saveKeybox() {
        scope.launch {
            keyboxWriteMutex.withLock {
                try {
                    val cleaned = withContext(Dispatchers.Default) {
                        FrameworkSettingsHelper.cleanAndValidateKeybox(keyboxXml)
                    }
                    val profileKey = if (keyboxProfile == "rkp") KaoriosFramework.KAORIOS_KEYBOX_RKP_XML else KaoriosFramework.KAORIOS_KEYBOX_HW_XML
                    val result = withContext(Dispatchers.IO) {
                        systemManager.putGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, keyboxProfile)
                            .combinedWith(saveIntegrityField(profileKey, cleaned))
                            .combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_XML, cleaned))
                    }
                    if (result.valueWritten) keyboxXml = cleaned
                    showSaveToast(result)
                } catch (error: KeyboxFailure) {
                    Toast.makeText(context, context.keyboxErrorMessage(error.code), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun isServerKeyboxValid(status: String): Boolean {
        return !status.equals("revoked", ignoreCase = true) &&
            !status.equals("invalid", ignoreCase = true) &&
            !status.equals("expired", ignoreCase = true)
    }

    fun switchKeyboxProfile(newProfile: String) {
        scope.launch {
            keyboxWriteMutex.withLock {
                if (keyboxProfile == newProfile) return@withLock
                val profileResult = withContext(Dispatchers.IO) {
                    systemManager.putGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, newProfile)
                }
                if (profileResult.valueWritten) keyboxProfile = newProfile
                if (!profileResult.success) {
                    showSaveToast(profileResult)
                    return@withLock
                }
                val key = if (newProfile == "rkp") KaoriosFramework.KAORIOS_KEYBOX_RKP_XML else KaoriosFramework.KAORIOS_KEYBOX_HW_XML
                var xml = withContext(Dispatchers.IO) {
                    val stored = systemManager.getGlobalString(key, "") ?: ""
                    if (newProfile == "hw") {
                        val rkpStored = systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_RKP_XML, "") ?: ""
                        val hwServerCount = runCatching {
                            KeyboxStatusRepository.fetch().keyboxes.count { !it.isRkp && isServerKeyboxValid(it.status) }
                        }.getOrDefault(0)
                        if (hwServerCount == 0 && (stored.isBlank() || stored == rkpStored)) {
                            ""
                        } else {
                            stored
                        }
                    } else {
                        stored
                    }
                }
                if (newProfile == "rkp" && xml.isBlank()) {
                    val fetched = withContext(Dispatchers.IO) {
                        runCatching {
                            val status = KeyboxStatusRepository.fetch()
                            val rkpItem = status.keyboxes.firstOrNull {
                                it.isRkp && isServerKeyboxValid(it.status)
                            }
                            if (rkpItem != null) {
                                val raw = KeyboxStatusRepository.downloadKeybox(rkpItem.downloadUrl)
                                FrameworkSettingsHelper.cleanAndValidateKeybox(raw)
                            } else null
                        }.getOrNull()
                    }
                    if (!fetched.isNullOrBlank()) {
                        xml = fetched
                        withContext(Dispatchers.IO) { saveIntegrityField(key, xml) }
                    }
                }
                keyboxXml = xml
                if (xml.isNotBlank()) {
                    val result = withContext(Dispatchers.IO) {
                        saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_XML, xml)
                    }
                    if (!result.success) showSaveToast(result)
                }
            }
        }
    }

    fun saveSecurityPatch() {
        val t = SecurityPatchFormatter.toDigitsOnlyYyyyMmDdOrEmpty(securityPatch)
        val hasDigit = securityPatch.any { it.isDigit() }
        if (hasDigit && t.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.fw_patch_invalid_date), Toast.LENGTH_SHORT).show()
            return
        }
        val formattedPatch = securityPatch.trim()
        val syncPif = formattedPatch.isNotEmpty() && pifConfig.isNotBlank()
        val updatedPif = if (syncPif) {
            FrameworkSettingsHelper.mergePifFieldChange(pifConfig, "SECURITY_PATCH", formattedPatch)
        } else null

        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val pifResult = if (updatedPif != null) {
                    saveIntegrityField(KaoriosFramework.KAORIOS_PIF_CONFIG, updatedPif)
                } else GlobalWriteResult(success = true, suggestFallback = false)
                pifResult.combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_SECURITY_PATCH, t))
            }
            if (updatedPif != null && ok.valueWritten) {
                pifConfig = updatedPif
            }
            showSaveToast(ok)
        }
    }

    fun saveTargets(showToast: Boolean = true) {
        val previous = packageLines
        val filtered = filterInstalledTargetLines(packageLines)
        packageLines = filtered
        scope.launch {
            val ok = withContext(Dispatchers.IO) { saveTargetsToFramework(filtered) }
            if (!ok.valueWritten) {
                packageLines = previous
            }
            if (showToast || !ok.valueWritten || ok.isPartial) showSaveToast(ok)
        }
    }

    fun reloadPifConfig() {
        scope.launch {
            val (config, patch) = withContext(Dispatchers.IO) {
                Pair(
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_PIF_CONFIG, "") ?: "",
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_SECURITY_PATCH, "") ?: ""
                )
            }
            pifConfig = FrameworkSettingsHelper.normalizePifConfig(config)
            securityPatch = SecurityPatchFormatter.globalStoredToCompactEight(patch)
        }
    }

    fun reloadKeybox() {
        scope.launch {
            val profile = withContext(Dispatchers.IO) {
                systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, "hw") ?: "hw"
            }
            keyboxProfile = if (profile.equals("rkp", ignoreCase = true)) "rkp" else "hw"
            val key = if (keyboxProfile == "rkp") KaoriosFramework.KAORIOS_KEYBOX_RKP_XML else KaoriosFramework.KAORIOS_KEYBOX_HW_XML
            var xml = withContext(Dispatchers.IO) {
                val stored = systemManager.getGlobalString(key, "") ?: ""
                if (keyboxProfile == "hw") {
                    val rkpStored = systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_RKP_XML, "") ?: ""
                    val hwServerCount = runCatching {
                        KeyboxStatusRepository.fetch().keyboxes.count { !it.isRkp && isServerKeyboxValid(it.status) }
                    }.getOrDefault(0)
                    if (hwServerCount == 0 && (stored.isBlank() || stored == rkpStored)) "" else stored
                } else if (stored.isBlank()) {
                    runCatching {
                        val rkpItem = KeyboxStatusRepository.fetch().keyboxes.firstOrNull {
                            it.isRkp && isServerKeyboxValid(it.status)
                        }
                        if (rkpItem != null) {
                            val raw = KeyboxStatusRepository.downloadKeybox(rkpItem.downloadUrl)
                            val cleaned = FrameworkSettingsHelper.cleanAndValidateKeybox(raw)
                            saveIntegrityField(key, cleaned)
                            cleaned
                        } else ""
                    }.getOrDefault("")
                } else {
                    stored
                }
            }
            keyboxXml = xml
        }
    }

    fun reloadSecurityPatch() {
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                systemManager.getGlobalString(KaoriosFramework.KAORIOS_SECURITY_PATCH, "") ?: ""
            }
            securityPatch = SecurityPatchFormatter.globalStoredToCompactEight(raw)
        }
    }

    fun reloadTargets() {
        scope.launch {
            val target = withContext(Dispatchers.IO) {
                systemManager.getGlobalString(KaoriosFramework.KAORIOS_TARGET_TXT, "") ?: ""
            }
            val parsed = withContext(Dispatchers.Default) {
                FrameworkSettingsHelper.parseTargetLines(target)
            }
            packageLines = filterInstalledTargetLines(parsed)
        }
    }

    /**
     * Gộp làm mới catalog app (cho picker) và đọc lại target từ Settings trong một coroutine,
     * tránh race khi gọi [loadAppList] và [reloadTargets] tách biệt.
     */
    fun refreshInstalledAppsAndReloadTargetsFromSettings() {
        scope.launch {
            appPickerLoading = true
            try {
                val loaded = InstalledAppsRepository.getInstalledApps(
                    context = context,
                    forceRefresh = true
                )
                appGroups = loaded
                val target = withContext(Dispatchers.IO) {
                    systemManager.getGlobalString(KaoriosFramework.KAORIOS_TARGET_TXT, "") ?: ""
                }
                val parsed = withContext(Dispatchers.Default) {
                    FrameworkSettingsHelper.parseTargetLines(target)
                }
                packageLines = filterInstalledTargetLines(parsed)
            } finally {
                appPickerLoading = false
            }
        }
    }

    fun reloadAllFromDevice() {
        reloadPifConfig()
        reloadKeybox()
        reloadSecurityPatch()
        reloadTargets()
    }

    fun openTargetDialog(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        trickyDialogPackage = pkg
        val existing = packageLines.firstOrNull {
            it.packageName.equals(pkg, ignoreCase = true)
        }
        trickyDialogMode = existing?.mode ?: TrickyPackageMode.AUTO
        trickyDialogUsePif = existing?.usePif == true
        trickyDialogVisible = true
    }

    fun saveTargetFromDialog() {
        val pkg = trickyDialogPackage.trim()
        if (pkg.isEmpty()) return
        packageLines = filterInstalledTargetLines(
            packageLines
                .filterNot { it.packageName.equals(pkg, ignoreCase = true) } +
                TrickyPackageLine(pkg, trickyDialogMode, trickyDialogUsePif)
        )
        saveTargets(showToast = true)
        trickyDialogVisible = false
    }

    fun removeTargetPackage(packageName: String) {
        packageLines = filterInstalledTargetLines(
            packageLines.filterNot { it.packageName.equals(packageName, ignoreCase = true) }
        )
        saveTargets(showToast = false)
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

    var importConsumer by remember { mutableStateOf<(suspend (String) -> GlobalWriteResult?)?>(null) }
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
                if (result != null) showSaveToast(result)
            } catch (error: KeyboxFailure) {
                Toast.makeText(context, context.keyboxErrorMessage(error.code), Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                showSaveToast(GlobalWriteResult(success = false, suggestFallback = false))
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

    fun startImport(handler: suspend (String) -> GlobalWriteResult?) {
        importConsumer = handler
        importLauncher.launch("*/*")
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
            packageLines = filterInstalledTargetLines(packageLines)
        }
    }

    LaunchedEffect(Unit) {
        if (!integrityPrefs.hasInitializedDefaultTargets) {
            val currentTarget = withContext(Dispatchers.IO) {
                systemManager.getGlobalString(KaoriosFramework.KAORIOS_TARGET_TXT, null)
            }
            if (currentTarget == null) {
                val defaultTargets = """
                    com.google.android.gms
                    com.google.android.gsf
                    com.android.vending
                    com.google.android.gms.unstable
                    com.google.android.apps.walletnfcrel
                    gr.nikolasspyr.integritycheck
                    io.github.vvb2060.keyattestation
                    io.github.vvb2060.mahoshojo
                    icu.nullptr.nativetest
                    com.reveny.nativecheck
                    com.zhenxi.hunter
                    io.github.qwq233.keyattestation
                    com.android.nativetest
                    io.liankong.riskdetector
                    luna.safe.luna
                    com.VCB!
                    com.hdbank.dihdbank!
                """.trimIndent()
                val parsed = FrameworkSettingsHelper.parseTargetLines(defaultTargets)
                val result = withContext(Dispatchers.IO) {
                    saveTargetsToFramework(parsed)
                }
                if (!result.success) showSaveToast(result)
                integrityPrefs.hasInitializedDefaultTargets = result.valueWritten
            } else {
                integrityPrefs.hasInitializedDefaultTargets = true
            }
        }

        // Auto-init PIF config from DataManager file when Settings Global is null
        val currentPif = withContext(Dispatchers.IO) {
            systemManager.getGlobalString(KaoriosFramework.KAORIOS_PIF_CONFIG, null)
        }
        if (currentPif == null) {
            val dataDir = File(context.filesDir, "Toolbox-data")
            val pifFile = File(dataDir, "Pif-props.json")
            if (pifFile.exists()) {
                val pifText = withContext(Dispatchers.IO) {
                    runCatching { pifFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                }
                if (pifText.isNotBlank()) {
                    val normalizedPif = FrameworkSettingsHelper.normalizePifConfig(pifText.trim())
                    val result = withContext(Dispatchers.IO) {
                        IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                            systemManager,
                            KaoriosFramework.KAORIOS_PIF_CONFIG,
                            normalizedPif
                        )
                    }
                    if (!result.success) showSaveToast(result)
                }
            }
        }

        // Auto-init keybox from DataManager file when Settings Global is null
        val currentKeybox = withContext(Dispatchers.IO) {
            systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_XML, null)
        }
        if (currentKeybox == null) {
            val dataDir = File(context.filesDir, "Toolbox-data")
            val kbFile = File(dataDir, "Keybox.xml")
            if (kbFile.exists()) {
                val raw = withContext(Dispatchers.IO) {
                    runCatching { kbFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                }
                if (raw.isNotBlank()) {
                    try {
                        val cleaned = withContext(Dispatchers.Default) {
                            FrameworkSettingsHelper.cleanAndValidateKeybox(raw)
                        }
                        val result = withContext(Dispatchers.IO) {
                            IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                                systemManager, KaoriosFramework.KAORIOS_KEYBOX_XML, cleaned
                            )
                        }
                        if (!result.success) showSaveToast(result)
                    } catch (error: KeyboxFailure) {
                        Toast.makeText(context, context.keyboxErrorMessage(error.code), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        // Auto-init security patch from DataManager file (Pif-props.json) when Settings Global is null
        val currentPatch = withContext(Dispatchers.IO) {
            systemManager.getGlobalString(KaoriosFramework.KAORIOS_SECURITY_PATCH, null)
        }
        if (currentPatch == null) {
            val dataDir = File(context.filesDir, "Toolbox-data")
            val pifFile = File(dataDir, "Pif-props.json")
            val pifText = if (pifFile.exists()) {
                withContext(Dispatchers.IO) {
                    runCatching { pifFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                }
            } else ""
            val pifMap = withContext(Dispatchers.Default) {
                FrameworkSettingsHelper.parsePifConfigToMap(pifText)
            }
            val patchFromPif = SecurityPatchFormatter.compactFromPifSecurityPatchField(
                pifMap["SECURITY_PATCH"]
            )
            if (!patchFromPif.isNullOrBlank()) {
                val result = withContext(Dispatchers.IO) {
                    IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                        systemManager,
                        KaoriosFramework.KAORIOS_SECURITY_PATCH,
                        patchFromPif
                    )
                }
                if (!result.success) showSaveToast(result)
            } else {
                val todayPatch = SecurityPatchFormatter.todayYyyyMmDd()
                if (!todayPatch.isNullOrBlank()) {
                    val result = withContext(Dispatchers.IO) {
                        IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                            systemManager,
                            KaoriosFramework.KAORIOS_SECURITY_PATCH,
                            todayPatch
                        )
                    }
                    if (!result.success) showSaveToast(result)
                }
            }
        }

        val currentStrong = withContext(Dispatchers.IO) {
            systemManager.getGlobalString(KaoriosFramework.KAORIOS_ALWAYS_STRONG, "1") != "0"
        }
        alwaysStrong = currentStrong

        reloadAllFromDevice()
        loadAppList(forceRefresh = false)
    }

    var keyboxSummary by remember { mutableStateOf<KeyboxSummaryResult>(KeyboxSummaryResult.Empty) }
    LaunchedEffect(keyboxXml, autoKeybox) {
        if (!autoKeybox) {
            keyboxSummary = KeyboxSummaryResult.Empty
            return@LaunchedEffect
        }
        keyboxSummary = withContext(Dispatchers.Default) {
            FrameworkSettingsHelper.summarizeKeyboxXml(keyboxXml)
        }
    }

    IntegrityPage(
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.integrity_fix),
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
                },
            )
        }
    ) {
        item {
            IntegrityTargetsCard(
                targets = visiblePackageLines, apps = appEntryMap, loading = appPickerLoading,
                modeLabel = ::modeLabel,
                onPick = {
                    haptic()
                    appPickerVisible = true
                },
                onExport = {
                    haptic()
                    startExport(
                        "tricky_target.txt",
                        FrameworkSettingsHelper.serializeTargetLines(packageLines)
                    )
                },
                onImport = {
                    haptic()
                    startImport { text ->
                        val previous = packageLines
                        val filtered = filterInstalledTargetLines(
                            FrameworkSettingsHelper.parseTargetLines(text)
                        )
                        packageLines = filtered
                        val result = withContext(Dispatchers.IO) {
                            saveTargetsToFramework(filtered)
                        }
                        if (!result.valueWritten) {
                            packageLines = previous
                        }
                        result
                    }
                },
                onSave = {
                    haptic()
                    saveTargets(showToast = true)
                },
                onReload = {
                    haptic()
                    refreshInstalledAppsAndReloadTargetsFromSettings()
                },
                onOpen = ::openTargetDialog, onRemove = ::removeTargetPackage
            )
        }

        item {
            IntegrityEditorCard(
                title = stringResource(R.string.fw_pif_config_title), onClear = { pifConfig = ""; securityPatch = "" }, autoManaged = autoPif,
                actions = {
                    CardImportExportRow(
                        onExport = { startExport("pif_config.txt", pifConfig) },
                        onImport = {
                            startImport { text ->
                                val normalized = FrameworkSettingsHelper.normalizePifConfig(text)
                                pifConfig = normalized
                                val pifMap = FrameworkSettingsHelper.parsePifConfigToMap(normalized)
                                val patchFromPif = SecurityPatchFormatter.compactFromPifSecurityPatchField(pifMap["SECURITY_PATCH"])
                                if (!patchFromPif.isNullOrBlank()) {
                                    securityPatch = patchFromPif
                                }
                                withContext(Dispatchers.IO) {
                                    if (securityPatch.isNotBlank()) {
                                        saveIntegrityField(KaoriosFramework.KAORIOS_SECURITY_PATCH, securityPatch)
                                    }
                                    saveIntegrityField(KaoriosFramework.KAORIOS_PIF_CONFIG, normalized)
                                }
                            }
                        },
                        importEnabled = !autoPif
                    )
                    Spacer(Modifier.height(8.dp))
                    KaoriosOutlinedButton(
                        onClick = {
                            haptic()
                            pifPresetsDialogVisible = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Devices, null, Modifier.padding(end = 6.dp))
                        ToolActionText(stringResource(R.string.fw_pif_presets_btn))
                    }
                    if (autoPif) {
                        Text(
                            stringResource(R.string.fw_pif_presets_disables_auto),
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    CardSaveReloadRow(
                        onSave = { savePifConfig() },
                        onReload = { reloadPifConfig() },
                        saveEnabled = !autoPif
                    )
                    Spacer(Modifier.height(8.dp))
                },
                editor = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((key, title, default) in listOf(
                            Triple(KaoriosFramework.KAORIOS_SPOOF_GMS, R.string.fw_spoof_gms, true),
                            Triple(KaoriosFramework.KAORIOS_SPOOF_VENDING, R.string.fw_spoof_vending, true),
                            Triple(KaoriosFramework.KAORIOS_ALWAYS_STRONG, R.string.fw_always_strong, false)
                        )) {
                            var checked by remember(key) { mutableStateOf(default) }
                            LaunchedEffect(key) {
                                checked = withContext(Dispatchers.IO) {
                                    FrameworkSettingsHelper.settingToBool(systemManager.getGlobalString(key, null), default)
                                }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(title), modifier = Modifier.weight(1f))
                                KaoriosSwitch(checked = checked, onCheckedChange = { value ->
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            saveIntegrityField(key, FrameworkSettingsHelper.boolToSetting(value))
                                        }
                                        if (result.valueWritten) {
                                            checked = value
                                            if (key == KaoriosFramework.KAORIOS_ALWAYS_STRONG) alwaysStrong = value
                                        }
                                        showSaveToast(result)
                                    }
                                })
                            }
                        }
                        KaoriosDivider(color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        if (autoPif) {
                            PifSummaryPanel(pifConfig = pifConfig)
                        } else {
                            PifConfigFieldsEditor(
                                pifConfig = pifConfig,
                                onPifConfigChange = { updated ->
                                    pifConfig = updated
                                    val pifMap = FrameworkSettingsHelper.parsePifConfigToMap(updated)
                                    val patchInPif = pifMap["SECURITY_PATCH"].orEmpty().ifBlank {
                                        pifMap["*.security_patch"].orEmpty()
                                    }
                                    if (patchInPif.isNotBlank()) {
                                        securityPatch = SecurityPatchFormatter.globalStoredToCompactEight(patchInPif)
                                    }
                                },
                                enabled = true
                            )
                        }
                    }
                }
            )
        }

        item {
            IntegrityEditorCard(
                title = stringResource(R.string.fw_keybox_title),
                onClear = { keyboxXml = "" },
                autoManaged = autoKeybox,
                headerAction = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        KaoriosIconButton(
                            onClick = {
                                haptic()
                                rkpKeyboxDialogVisible = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = stringResource(R.string.fw_keybox_rkp_title),
                                tint = KaoriosTheme.colorScheme.primary
                            )
                        }
                        KaoriosIconButton(
                            onClick = {
                                haptic()
                                keyboxPickerDialogVisible = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.fw_keybox_picker_settings),
                                tint = KaoriosTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    CardImportExportRow(
                        onExport = { startExport("keybox.xml", keyboxXml) },
                        onImport = {
                            startImport { raw ->
                                val cleaned = withContext(Dispatchers.Default) {
                                    FrameworkSettingsHelper.cleanAndValidateKeybox(raw)
                                }
                                val profileKey = if (keyboxProfile == "rkp") KaoriosFramework.KAORIOS_KEYBOX_RKP_XML else KaoriosFramework.KAORIOS_KEYBOX_HW_XML
                                val result = withContext(Dispatchers.IO) {
                                    saveIntegrityField(profileKey, cleaned)
                                    saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_XML, cleaned)
                                }
                                if (result.valueWritten) keyboxXml = cleaned
                                result
                            }
                        },
                        importEnabled = !autoKeybox
                    )
                    Spacer(Modifier.height(8.dp))
                    CardSaveReloadRow(
                        onSave = { saveKeybox() },
                        onReload = { reloadKeybox() },
                        saveEnabled = !autoKeybox
                    )
                    Spacer(Modifier.height(8.dp))
                },
                editor = {
                    var hwAvailableCount by remember { mutableStateOf(0) }
                    var rkpAvailableCount by remember { mutableStateOf(0) }
                    LaunchedEffect(Unit) {
                        val status = withContext(Dispatchers.IO) {
                            runCatching { KeyboxStatusRepository.fetch() }.getOrNull()
                        }
                        val valid = status?.keyboxes?.filter { isServerKeyboxValid(it.status) }.orEmpty()
                        hwAvailableCount = valid.count { !it.isRkp }
                        rkpAvailableCount = valid.count { it.isRkp }
                        if (keyboxProfile == "hw" && hwAvailableCount == 0) {
                            val rkpStored = withContext(Dispatchers.IO) {
                                systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_RKP_XML, "") ?: ""
                            }
                            if (keyboxXml == rkpStored) {
                                keyboxXml = ""
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        KaoriosChip(
                            selected = keyboxProfile == "hw",
                            onClick = {
                                haptic()
                                switchKeyboxProfile("hw")
                            },
                            label = { Text("${stringResource(R.string.fw_keybox_profile_hw)} ($hwAvailableCount)") }
                        )
                        KaoriosChip(
                            selected = keyboxProfile == "rkp",
                            onClick = {
                                haptic()
                                switchKeyboxProfile("rkp")
                            },
                            label = { Text("${stringResource(R.string.fw_keybox_profile_rkp)} ($rkpAvailableCount)") }
                        )
                    }
                    if (autoKeybox) {
                        KeyboxSummaryPanel(result = keyboxSummary)
                    } else {
                        val keyboxPlaceholder = if (keyboxProfile == "hw" && hwAvailableCount == 0) {
                            "Không có key khả dụng, sử dụng key riêng của bạn\n(Paste your own key here)"
                        } else {
                            "Paste your own key here"
                        }
                        KaoriosTextField(
                            value = keyboxXml,
                            onValueChange = { keyboxXml = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.fw_keybox_hint)) },
                            placeholder = { Text(keyboxPlaceholder) },
                            minLines = 8,
                            maxLines = 16,
                            enabled = true
                        )
                    }
                }
            )
        }
    }

    if (syncLogVisible) DataSyncLogDialog(systemManager, onDismiss = { syncLogVisible = false }, onSuccess = {
        reloadPifConfig()
        reloadKeybox()
        reloadSecurityPatch()
        reloadTargets()
    })

    if (integritySettingsVisible) {
        val patchSource = remember(autoPrefsTick) { integrityPrefs.securityPatchSource }
        KaoriosDialog(
            onDismissRequest = { integritySettingsVisible = false },
            title = { Text(stringResource(R.string.fw_integrity_auto_settings_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.fw_integrity_auto_pif),
                            style = KaoriosTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        KaoriosSwitch(
                            label = stringResource(R.string.fw_integrity_auto_pif),
                    checked = autoPif,
                            onCheckedChange = {
                                haptic()
                                integrityPrefs.autoUpdatePif = it
                                autoPrefsTick++
                                if (it) {
                                    scope.launch {
                                        com.kousei.kaorios.data.IntegrityDataAutoSync.syncPif(
                                            context, systemManager
                                        )
                                        reloadPifConfig()
                                    }
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.fw_integrity_auto_keybox),
                            style = KaoriosTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        KaoriosSwitch(
                            label = stringResource(R.string.fw_integrity_auto_keybox),
                    checked = autoKeybox,
                            onCheckedChange = {
                                haptic()
                                integrityPrefs.autoUpdateKeybox = it
                                autoPrefsTick++
                                if (it) {
                                    scope.launch {
                                        com.kousei.kaorios.data.IntegrityDataAutoSync.syncKeybox(
                                            context, systemManager
                                        )
                                        reloadKeybox()
                                    }
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            stringResource(R.string.fw_integrity_auto_patch),
                            style = KaoriosTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        KaoriosSwitch(
                            label = stringResource(R.string.fw_integrity_auto_patch),
                    checked = autoPatch,
                            onCheckedChange = {
                                haptic()
                                integrityPrefs.autoUpdateSecurityPatch = it
                                autoPrefsTick++
                                if (it) {
                                    scope.launch {
                                        com.kousei.kaorios.data.IntegrityDataAutoSync.syncSecurityPatch(
                                            context, systemManager, integrityPrefs
                                        )
                                        reloadSecurityPatch()
                                    }
                                }
                            }
                        )
                    }
                    if (autoPatch) {
                        Text(
                            stringResource(R.string.fw_integrity_patch_source_label),
                            style = KaoriosTheme.typography.labelMedium,
                            color = KaoriosTheme.colorScheme.primary
                        )
                        KaoriosRadioOption(
                            label = stringResource(R.string.fw_integrity_patch_source_today),
                            selected = patchSource == IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_TODAY,
                            onClick = {
                                haptic()
                                integrityPrefs.securityPatchSource = IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_TODAY
                                autoPrefsTick++
                            }
                        )
                        KaoriosRadioOption(
                            label = stringResource(R.string.fw_integrity_patch_source_pif),
                            selected = patchSource == IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_FROM_PIF,
                            onClick = {
                                haptic()
                                integrityPrefs.securityPatchSource = IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_FROM_PIF
                                autoPrefsTick++
                            }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.fw_integrity_always_strong),
                                style = KaoriosTheme.typography.bodyMedium
                            )
                            Text(
                                stringResource(R.string.fw_integrity_always_strong_desc),
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        KaoriosSwitch(
                            label = stringResource(R.string.fw_integrity_always_strong),
                            checked = alwaysStrong,
                            onCheckedChange = {
                                haptic()
                                alwaysStrong = it
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        systemManager.putGlobalString(
                                            KaoriosFramework.KAORIOS_ALWAYS_STRONG,
                                            if (it) "1" else "0"
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KaoriosTextButton(text = stringResource(R.string.fw_integrity_refresh_data),
                            onClick = {
                            haptic()
                            integritySettingsVisible = false
                            syncLogVisible = true
                        }
                    )
                    KaoriosTextButton(text = stringResource(R.string.close),
                            onClick = {
                        haptic()
                        integritySettingsVisible = false
                    })
                }
            }
        )
    }

    if (appPickerVisible) {
        AppPickerDialog(
            appGroups = appGroups,
            isLoading = appPickerLoading,
            onRefresh = { loadAppList(forceRefresh = true) },
            onDismiss = { appPickerVisible = false },
            onSelect = { selected ->
                appPickerVisible = false
                openTargetDialog(selected.packageName)
            }
        )
    }

    if (trickyDialogVisible) {
        val appInfo = appForPackage(trickyDialogPackage)
        val appIcon = appInfo?.appIcon
        val appLabel = appInfo?.appLabel?.takeIf { it.isNotBlank() } ?: trickyDialogPackage

        KaoriosDialog(
            onDismissRequest = { trickyDialogVisible = false },
            title = { Text(stringResource(R.string.fw_tricky_edit_title)) },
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
                            Text(
                                text = appLabel,
                                style = KaoriosTheme.typography.titleSmall,
                                color = KaoriosTheme.colorScheme.primary
                            )
                            Text(
                                text = trickyDialogPackage,
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KaoriosChip(
                            selected = trickyDialogMode == TrickyPackageMode.AUTO,
                            onClick = {
                                haptic()
                                trickyDialogMode = TrickyPackageMode.AUTO
                            },
                            label = { Text(stringResource(R.string.fw_mode_auto)) }
                        )
                        KaoriosChip(
                            selected = trickyDialogMode == TrickyPackageMode.LEAF_HACK,
                            onClick = {
                                haptic()
                                trickyDialogMode = TrickyPackageMode.LEAF_HACK
                            },
                            label = { Text(stringResource(R.string.fw_mode_leaf)) }
                        )
                        KaoriosChip(
                            selected = trickyDialogMode == TrickyPackageMode.GENERATE,
                            onClick = {
                                haptic()
                                trickyDialogMode = TrickyPackageMode.GENERATE
                            },
                            label = { Text(stringResource(R.string.fw_mode_gen)) }
                        )
                        KaoriosChip(
                            selected = trickyDialogMode == TrickyPackageMode.SKIP,
                            onClick = {
                                haptic()
                                trickyDialogMode = TrickyPackageMode.SKIP
                            },
                            label = { Text(stringResource(R.string.fw_mode_skip)) }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic()
                                trickyDialogUsePif = !trickyDialogUsePif
                            }
                    ) {
                        KaoriosCheckbox(
                            label = stringResource(R.string.fw_mode_pif_checkbox),
                    checked = trickyDialogUsePif,
                            onCheckedChange = {
                                haptic()
                                trickyDialogUsePif = it
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.fw_mode_pif_checkbox),
                                style = KaoriosTheme.typography.bodyMedium,
                                color = KaoriosTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.fw_mode_pif_checkbox_desc),
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    saveTargetFromDialog()
                }) {
                    ToolActionText(stringResource(R.string.fw_save_button))
                }
            },
            dismissButton = {
                KaoriosTextButton(onClick = {
                    haptic()
                    trickyDialogVisible = false
                }) {
                    ToolActionText(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (pifPresetsDialogVisible) {
        PifDevicePickerDialog(
            onDismiss = { pifPresetsDialogVisible = false },
            onApply = { preset ->
                val json = preset.toJsonString()
                val patch = preset.securityPatch
                pifPresetsDialogVisible = false
                scope.launch {
                    val wasAutoPif = integrityPrefs.autoUpdatePif
                    if (wasAutoPif) {
                        integrityPrefs.autoUpdatePif = false
                        autoPrefsTick++
                    }
                    try {
                        val result = withContext(Dispatchers.IO) {
                            if (patch.isNotBlank()) {
                                saveIntegrityField(KaoriosFramework.KAORIOS_SECURITY_PATCH, patch)
                            }
                            saveIntegrityField(KaoriosFramework.KAORIOS_PIF_CONFIG, json)
                        }
                        if (result.valueWritten) {
                            pifConfig = json
                            if (patch.isNotBlank()) {
                                securityPatch = patch
                            }
                        } else if (wasAutoPif) {
                            integrityPrefs.autoUpdatePif = true
                            autoPrefsTick++
                        }
                        showSaveToast(result)
                    } catch (error: Exception) {
                        if (wasAutoPif) {
                            integrityPrefs.autoUpdatePif = true
                            autoPrefsTick++
                        }
                        throw error
                    }
                }
            }
        )
    }

    if (keyboxPickerDialogVisible) {
        KeyboxPickerDialog(
            onDismiss = { keyboxPickerDialogVisible = false },
            onApply = { item ->
                keyboxPickerDialogVisible = false
                scope.launch {
                    val wasAutoKeybox = integrityPrefs.autoUpdateKeybox
                    if (wasAutoKeybox) {
                        integrityPrefs.autoUpdateKeybox = false
                        autoPrefsTick++
                    }
                    Toast.makeText(context, R.string.fw_keybox_picker_downloading, Toast.LENGTH_SHORT).show()
                    try {
                        val rawXml = KeyboxStatusRepository.downloadKeybox(item.downloadUrl)
                        val cleaned = withContext(Dispatchers.Default) {
                            FrameworkSettingsHelper.cleanAndValidateKeybox(rawXml)
                        }
                        val selectedProfile = if (item.isRkp) "rkp" else "hw"
                        val profileKey = if (item.isRkp) KaoriosFramework.KAORIOS_KEYBOX_RKP_XML else KaoriosFramework.KAORIOS_KEYBOX_HW_XML
                        val result = keyboxWriteMutex.withLock {
                            val written = withContext(Dispatchers.IO) {
                                saveIntegrityField(profileKey, cleaned)
                                    .combinedWith(systemManager.putGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, selectedProfile))
                                    .combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_XML, cleaned))
                            }
                            if (written.valueWritten) keyboxProfile = selectedProfile
                            written
                        }
                        if (result.valueWritten) {
                            keyboxXml = cleaned
                        } else if (wasAutoKeybox) {
                            integrityPrefs.autoUpdateKeybox = true
                            autoPrefsTick++
                        }
                        showSaveToast(result)
                    } catch (error: KeyboxFailure) {
                        if (wasAutoKeybox) {
                            integrityPrefs.autoUpdateKeybox = true
                            autoPrefsTick++
                        }
                        Toast.makeText(context, context.keyboxErrorMessage(error.code), Toast.LENGTH_LONG).show()
                    } catch (error: Exception) {
                        if (wasAutoKeybox) {
                            integrityPrefs.autoUpdateKeybox = true
                            autoPrefsTick++
                        }
                        Toast.makeText(context, error.message ?: "Failed to download keybox", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (rkpKeyboxDialogVisible) {
        RkpKeyboxDialog(
            systemManager = systemManager,
            onDismiss = { rkpKeyboxDialogVisible = false },
            onApplyKeybox = { xml ->
                scope.launch {
                    val wasAutoKeybox = integrityPrefs.autoUpdateKeybox
                    if (wasAutoKeybox) {
                        integrityPrefs.autoUpdateKeybox = false
                        autoPrefsTick++
                    }
                    val cleaned = withContext(Dispatchers.Default) {
                        runCatching { FrameworkSettingsHelper.cleanAndValidateKeybox(xml) }.getOrDefault(xml)
                    }
                    val result = keyboxWriteMutex.withLock {
                        val written = withContext(Dispatchers.IO) {
                            systemManager.putGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, "rkp")
                                .combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_RKP_XML, cleaned))
                                .combinedWith(saveIntegrityField(KaoriosFramework.KAORIOS_KEYBOX_XML, cleaned))
                        }
                        if (written.valueWritten) keyboxProfile = "rkp"
                        written
                    }
                    if (result.valueWritten) {
                        keyboxXml = cleaned
                    } else if (wasAutoKeybox) {
                        integrityPrefs.autoUpdateKeybox = true
                        autoPrefsTick++
                    }
                    showSaveToast(result)
                }
            },
            onExportKeybox = { xml ->
                val cleaned = runCatching { FrameworkSettingsHelper.cleanAndValidateKeybox(xml) }.getOrDefault(xml)
                startExport("keybox.xml", cleaned)
            }
        )
    }
}

private fun pifMapValueIgnoreCase(map: Map<String, String>, canonicalKey: String): String? =
    map.entries.firstOrNull { it.key.equals(canonicalKey, ignoreCase = true) }?.value

@Composable
internal fun PifSummaryPanel(pifConfig: String) {
    val map = remember(pifConfig) { FrameworkSettingsHelper.parsePifConfigToMap(pifConfig) }
    val missing = stringResource(R.string.fw_keybox_summary_device_id_missing)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (pifConfig.isBlank()) {
            Text(
                text = stringResource(R.string.fw_pif_summary_empty),
                style = KaoriosTheme.typography.bodyMedium,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        } else {
            fun valueFor(key: String): String =
                pifMapValueIgnoreCase(map, key)?.trim().takeUnless { it.isNullOrEmpty() } ?: missing
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_pif_summary_label_brand),
                value = valueFor("BRAND")
            )
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_pif_summary_label_device),
                value = valueFor("DEVICE")
            )
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_pif_summary_label_model),
                value = valueFor("MODEL")
            )
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_pif_summary_label_security_patch),
                value = valueFor("SECURITY_PATCH")
            )
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_pif_summary_label_product),
                value = valueFor("PRODUCT")
            )
        }
    }
}

@Composable
private fun SecurityPatchSummaryPanel(securityPatch: String) {
    val compact = remember(securityPatch) {
        SecurityPatchFormatter.globalStoredToCompactEight(securityPatch)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (compact.isEmpty()) {
            Text(
                text = stringResource(R.string.fw_patch_summary_empty),
                style = KaoriosTheme.typography.bodyMedium,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        } else {
            KeyboxSummaryDetailRow(
                label = stringResource(R.string.fw_patch_summary_label_value),
                value = compact
            )
        }
    }
}

@Composable
private fun KeyboxSummaryPanel(result: KeyboxSummaryResult) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (result) {
            KeyboxSummaryResult.Empty -> {
                Text(
                    text = stringResource(R.string.fw_keybox_summary_empty),
                    style = KaoriosTheme.typography.bodyMedium,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
            KeyboxSummaryResult.ParseError -> {
                Text(
                    text = stringResource(R.string.fw_keybox_summary_parse_error),
                    style = KaoriosTheme.typography.bodyMedium,
                    color = KaoriosTheme.colorScheme.error
                )
            }
            is KeyboxSummaryResult.Ok -> {
                val info = result.info
                val noContent = info.deviceId.isNullOrBlank() &&
                    info.keyAlgorithmsDisplay.isBlank() &&
                    info.perAlgorithm.isEmpty()
                if (noContent) {
                    Text(
                        text = stringResource(R.string.fw_keybox_summary_no_keys),
                        style = KaoriosTheme.typography.bodyMedium,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    KeyboxSummaryDetailRow(
                        label = stringResource(R.string.fw_keybox_summary_label_device_id),
                        value = info.deviceId?.trim().takeUnless { it.isNullOrEmpty() }
                            ?: stringResource(R.string.fw_keybox_summary_device_id_missing)
                    )
                    KeyboxSummaryDetailRow(
                        label = stringResource(R.string.fw_keybox_summary_label_key_algorithm),
                        value = info.keyAlgorithmsDisplay.trim().takeIf { it.isNotEmpty() }
                            ?: stringResource(R.string.fw_keybox_summary_algorithm_missing)
                    )
                    KeyboxSummaryDetailRow(
                        label = stringResource(R.string.fw_keybox_summary_label_ecdsa),
                        value = info.totalPemPiecesFor("ECDSA").toString()
                    )
                    KeyboxSummaryDetailRow(
                        label = stringResource(R.string.fw_keybox_summary_label_rsa),
                        value = info.totalPemPiecesFor("RSA").toString()
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyboxSummaryDetailRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "$label:",
            style = KaoriosTheme.typography.labelMedium,
            color = KaoriosTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = KaoriosTheme.typography.bodyMedium,
            color = KaoriosTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SecurityPatchCompactField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true
) {
    val compactStyle = KaoriosTheme.typography.bodySmall
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.fw_patch_hint),
            style = KaoriosTheme.typography.labelSmall,
            color = KaoriosTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        KaoriosTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = compactStyle,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = {
                Text(
                    text = stringResource(R.string.fw_patch_format_hint),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        )
    }
}

@Composable
private fun PifConfigFieldsEditor(
    pifConfig: String,
    onPifConfigChange: (String) -> Unit,
    enabled: Boolean = true
) {
    val pifKeys = remember(pifConfig) {
        val rawKeys = FrameworkSettingsHelper.pifFieldKeysForEditor(pifConfig)
        val hasPrimaryPatch = rawKeys.any { it.equals("SECURITY_PATCH", true) }
        rawKeys.filterNot { key ->
            hasPrimaryPatch && key.equals("*.security_patch", true)
        }
    }
    val pifMap = remember(pifConfig) { FrameworkSettingsHelper.parsePifConfigToMap(pifConfig) }
    val rowBlockHeight = 56.dp
    val maxVisibleRows = 6
    val compactStyle = KaoriosTheme.typography.bodySmall
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = rowBlockHeight * maxVisibleRows)
    ) {
        if (pifKeys.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.fw_pif_fields_empty_hint),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(
                count = pifKeys.size,
                key = { index -> pifKeys[index] }
            ) { index ->
                val key = pifKeys[index]
                val value = pifMap[key].orEmpty()

                if (index > 0) Spacer(Modifier.height(4.dp))

                Text(
                    text = key,
                    style = KaoriosTheme.typography.labelSmall,
                    color = KaoriosTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                KaoriosTextField(
                    value = value,
                    onValueChange = { nv: String ->
                        onPifConfigChange(FrameworkSettingsHelper.mergePifFieldChange(pifConfig, key, nv))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = compactStyle,
                    enabled = enabled
                )
            }
        }
    }
}

@Composable
private fun CardTitleWithClear(
    title: String,
    onClear: () -> Unit,
    clearEnabled: Boolean = true,
    action: @Composable (() -> Unit)? = null
) {
    val haptic = rememberKaoriosHapticCallback()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = KaoriosTheme.typography.titleSmall,
            color = KaoriosTheme.colorScheme.primary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            action?.invoke()
            KaoriosIconButton(
                onClick = {
                    haptic()
                    onClear()
                },
                enabled = clearEnabled
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_clear))
            }
        }
    }
}

@Composable
internal fun CardImportExportRow(
    onExport: () -> Unit,
    onImport: () -> Unit,
    exportEnabled: Boolean = true,
    importEnabled: Boolean = true
) {
    val haptic = rememberKaoriosHapticCallback()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        KaoriosOutlinedButton(
            onClick = {
                haptic()
                onExport()
            },
            modifier = Modifier.weight(1f),
            enabled = exportEnabled
        ) {
            Icon(Icons.Default.Upload, null, Modifier.padding(end = 6.dp))
            ToolActionText(stringResource(R.string.fw_export))
        }
        KaoriosOutlinedButton(
            onClick = {
                haptic()
                onImport()
            },
            modifier = Modifier.weight(1f),
            enabled = importEnabled
        ) {
            Icon(Icons.Default.Download, null, Modifier.padding(end = 6.dp))
            ToolActionText(stringResource(R.string.fw_import))
        }
    }
}

@Composable
internal fun CardSaveReloadRow(
    onSave: () -> Unit,
    onReload: () -> Unit,
    saveEnabled: Boolean = true
) {
    val haptic = rememberKaoriosHapticCallback()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        KaoriosOutlinedButton(
            onClick = {
                haptic()
                onSave()
            },
            modifier = Modifier.weight(1f),
            enabled = saveEnabled
        ) {
            Icon(Icons.Default.Save, null, Modifier.padding(end = 6.dp))
            ToolActionText(stringResource(R.string.fw_save_button))
        }
        KaoriosOutlinedButton(
            onClick = {
                haptic()
                onReload()
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Refresh, null, Modifier.padding(end = 6.dp))
            ToolActionText(stringResource(R.string.fw_reload_from_settings))
        }
    }
}

@Composable
private fun ToolActionText(value: String) {
    Text(
        text = value
    )
}

@Composable
internal fun IntegrityPage(topBar: @Composable () -> Unit, cards: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    KaoriosScaffold(containerColor = appScaffoldContainerColor(), topBar = topBar) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = cards
        )
    }
}

@Composable
internal fun IntegrityTargetsCard(
    targets: List<TrickyPackageLine>, apps: Map<String, com.kousei.kaorios.data.InstalledAppItem>,
    loading: Boolean, modeLabel: (TrickyPackageMode) -> String,
    onPick: () -> Unit, onExport: () -> Unit, onImport: () -> Unit,
    onSave: () -> Unit, onReload: () -> Unit,
    onOpen: (String) -> Unit, onRemove: (String) -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.fw_target_packages_title),
                style = KaoriosTheme.typography.titleSmall,
                color = KaoriosTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.fw_target_packages_desc_short),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            KaoriosOutlinedButton(
                onClick = onPick,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, null, Modifier.padding(end = 6.dp))
                ToolActionText(stringResource(R.string.fw_pick_from_apps))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                KaoriosOutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Upload, null, Modifier.padding(end = 6.dp))
                    ToolActionText(stringResource(R.string.fw_export))
                }
                KaoriosOutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Download, null, Modifier.padding(end = 6.dp))
                    ToolActionText(stringResource(R.string.fw_import))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                KaoriosOutlinedButton(
                    onClick = onSave,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Save, null, Modifier.padding(end = 6.dp))
                    ToolActionText(stringResource(R.string.fw_save_button))
                }
                KaoriosOutlinedButton(
                    onClick = onReload,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, null, Modifier.padding(end = 6.dp))
                    ToolActionText(stringResource(R.string.fw_reload_from_settings))
                }
            }

            Spacer(Modifier.height(10.dp))
            if (loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    KaoriosProgressIndicator(modifier = Modifier.size(32.dp))
                }
            } else if (targets.isEmpty()) {
                Text(
                    text = stringResource(R.string.fw_target_empty_hint),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val targetRowApprox = 60.dp
                val targetListMaxVisible = 5
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = targetRowApprox * targetListMaxVisible)
                ) {
                    items(
                        count = targets.size,
                        key = { index -> targets[index].packageName.lowercase() }
                    ) { index ->
                        val entry = targets[index]
                        if (index > 0) Spacer(Modifier.height(4.dp))
                        val appInfo = apps[entry.packageName.trim().lowercase()]
                        val appIcon = appInfo?.appIcon
                        val appLabel =
                            appInfo?.appLabel?.takeIf { it.isNotBlank() } ?: entry.packageName

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    haptic()
                                    onOpen(entry.packageName)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (appIcon != null) {
                                AsyncImage(
                                    model = appIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(26.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = KaoriosTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appLabel,
                                    style = KaoriosTheme.typography.bodyLarge,
                                    color = KaoriosTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.packageName,
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    text = modeLabel(entry.mode),
                                    style = KaoriosTheme.typography.labelLarge,
                                    color = KaoriosTheme.colorScheme.primary
                                )
                                if (entry.usePif) {
                                    Text(
                                        text = stringResource(R.string.fw_mode_pif_badge),
                                        style = KaoriosTheme.typography.labelSmall,
                                        color = KaoriosTheme.colorScheme.secondary
                                    )
                                }
                            }
                            KaoriosIconButton(onClick = {
                                haptic()
                                onRemove(entry.packageName)
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.fw_remove_package)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IntegrityEditorCard(
    title: String, onClear: () -> Unit, autoManaged: Boolean,
    actions: @Composable () -> Unit, editor: @Composable () -> Unit,
    headerAction: @Composable (() -> Unit)? = null
) {
    KaoriosCard {
        Column(Modifier.padding(16.dp)) {
            CardTitleWithClear(title, onClear, !autoManaged, headerAction)
            if (autoManaged) {
                Text(stringResource(R.string.fw_integrity_auto_managed_hint),
                    style = KaoriosTheme.typography.bodySmall, color = KaoriosTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
            }
            actions()
            editor()
        }
    }
}
