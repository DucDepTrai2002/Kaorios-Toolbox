package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.components.KaoriosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.R
import com.kousei.kaorios.data.HideListEntry
import com.kousei.kaorios.data.HideListSerializer
import com.kousei.kaorios.data.InstalledAppGroups
import com.kousei.kaorios.data.InstalledAppItem
import com.kousei.kaorios.data.InstalledAppsRepository
import com.kousei.kaorios.data.HmaAppRule
import com.kousei.kaorios.data.HmaConfig
import com.kousei.kaorios.data.HmaConfigSerializer
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.system.toastGlobalWriteResult
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tab "Tính năng ẩn" — điều khiển [KaoriosFramework.KAORIOS_HIDE_DEV] dạng JSON qua 2 card:
 *  - Card "Ẩn Developer Status": sửa field `hidedev` cho từng package.
 *  - Card "Ẩn App List": sửa field `hideapp`.
 *
 * Trạng thái quan sát:
 *  - Đọc [KaoriosFramework.KAORIOS_HIDE_APP_WORK] và [KaoriosFramework.KAORIOS_HIDE_DEV_WORK].
 *    Nếu thiếu quan sát → hiển thị cảnh báo, nhưng vẫn cho chỉnh cấu hình.
 *
 * Migration: khi raw value hiện tại là CSV cũ, [HideListSerializer.decode] vẫn parse ra list,
 * lần lưu đầu tiên sẽ ghi dưới dạng JSON mới — hook trong framework đã xử lý tương thích.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HideFeaturesToolScreen(
    systemManager: SystemManager,
    onBack: () -> Unit,
    readConfig: (String) -> Result<String?> = systemManager::readGlobalConfig,
    writeHideList: (String) -> GlobalWriteResult = { systemManager.putGlobalString(KaoriosFramework.KAORIOS_HIDE_DEV, it) },
    writeHmaConfig: (String) -> GlobalWriteResult = { systemManager.putGlobalString(KaoriosFramework.KAORIOS_HMA_CONFIG, it) }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()

    var entries by remember { mutableStateOf<List<HideListEntry>>(emptyList()) }
    var hideListReadable by remember { mutableStateOf(false) }
    var hmaConfigReadable by remember { mutableStateOf(false) }
    var savedConfigRead by remember { mutableStateOf(false) }
    var configReading by remember { mutableStateOf(false) }
    var hmaConfig by remember { mutableStateOf(HmaConfig()) }
    var unifiedDialogVisible by remember { mutableStateOf(false) }
    var hmaCallerPackage by remember { mutableStateOf("") }
    var hmaTargetPackages by remember { mutableStateOf<List<String>>(emptyList()) }
    var hmaTemplateNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var hmaRuleDraft by remember { mutableStateOf(HmaAppRule()) }
    var hideDevDraft by remember { mutableStateOf(false) }
    var hideAppDraft by remember { mutableStateOf(false) }
    var templateDrafts by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var hmaWriting by remember { mutableStateOf(false) }
    var customRomHide by remember { mutableStateOf(false) }
    var customRomHideWriting by remember { mutableStateOf(false) }
    var unifiedWriting by remember { mutableStateOf(false) }
    var unifiedSaveError by remember { mutableStateOf<Int?>(null) }
    var unifiedSubView by remember { mutableStateOf(UnifiedDialogSubView.RULE_EDITOR) }
    var targetPickerSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hmaTemplateDraftName by remember { mutableStateOf("") }

    var appGroups by remember { mutableStateOf<InstalledAppGroups?>(null) }
    var appPickerLoading by remember { mutableStateOf(false) }

    val appEntryMap = remember(appGroups) {
        buildMap<String, InstalledAppItem> {
            appGroups?.userApps?.forEach { put(it.packageName.lowercase(), it) }
            appGroups?.systemApps?.forEach { put(it.packageName.lowercase(), it) }
        }
    }

    suspend fun loadAppList(forceRefresh: Boolean) {
        appPickerLoading = true
        val groups = runCatching {
            InstalledAppsRepository.getInstalledApps(context, forceRefresh)
        }.getOrNull()
        appGroups = groups
        appPickerLoading = false
    }

    suspend fun readAll(forceRefresh: Boolean = false) {
        if (configReading || (!forceRefresh && (hmaWriting || unifiedWriting || unifiedDialogVisible))) return
        configReading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                val hideList = readConfig(KaoriosFramework.KAORIOS_HIDE_DEV)
                val raw = hideList.getOrNull()
                val hlReadable = hideList.isSuccess && HideListSerializer.isWellFormed(raw)
                val hlEntries = if (hlReadable) HideListSerializer.decode(raw) else emptyList()

                val hmaSaved = readConfig(KaoriosFramework.KAORIOS_HMA_CONFIG)
                val hmaRaw = hmaSaved.getOrNull()
                val parsedHma = HmaConfigSerializer.decode(hmaRaw)
                val hcReadable = hmaSaved.isSuccess && (hmaRaw.isNullOrBlank() ||
                    HmaConfigSerializer.isWellFormed(hmaRaw))
                val hc = if (hcReadable) parsedHma ?: HmaConfig() else HmaConfig()

                val crHide = systemManager.getSecureString(KaoriosFramework.CUSTOM_ROM_HIDE, null)
                    ?.trim()
                    .let { it == "1" || it.equals("true", ignoreCase = true) }
                Triple(Pair(hlReadable, hlEntries), Pair(hcReadable, hc), crHide)
            }
            hideListReadable = loaded.first.first
            entries = loaded.first.second
            hmaConfigReadable = loaded.second.first
            hmaConfig = loaded.second.second
            customRomHide = loaded.third
            savedConfigRead = true
        } finally {
            configReading = false
        }
    }

    fun setCustomRomHide(enabled: Boolean) {
        if (customRomHideWriting) return
        customRomHideWriting = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    systemManager.putSecureString(KaoriosFramework.CUSTOM_ROM_HIDE, if (enabled) "1" else "0")
                }
                if (result.valueWritten) {
                    customRomHide = enabled
                }
                if (!result.success) {
                    withContext(Dispatchers.Main) {
                        context.toastGlobalWriteResult(result)
                    }
                }
            } finally {
                customRomHideWriting = false
            }
        }
    }

    fun persistHmaConfig(updated: HmaConfig) {
        if (hmaWriting || configReading || !hmaConfigReadable) return
        hmaWriting = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    writeHmaConfig(if (HmaConfigSerializer.isEmpty(updated)) "" else HmaConfigSerializer.encode(updated))
                }
                if (result.valueWritten) {
                    hmaConfig = updated
                }
                if (!result.success) {
                    withContext(Dispatchers.Main) {
                        context.toastGlobalWriteResult(result)
                    }
                }
            } finally {
                hmaWriting = false
            }
        }
    }

    fun openUnifiedDialog(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || !hideListReadable) return
        val rule = hmaConfig.scope.entries.firstOrNull { it.key.equals(pkg, ignoreCase = true) }?.value
        hmaCallerPackage = pkg
        hmaRuleDraft = rule ?: HmaAppRule()
        hmaTargetPackages = rule?.extraAppList.orEmpty()
        targetPickerSelection = rule?.extraAppList.orEmpty().toSet()
        hmaTemplateNames = rule?.applyTemplates.orEmpty()
        hideDevDraft = entries.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.hideDev == true
        hideAppDraft = entries.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.hideApp == true
        templateDrafts = emptyMap()
        hmaTemplateDraftName = ""
        unifiedSaveError = null
        unifiedSubView = UnifiedDialogSubView.RULE_EDITOR
        unifiedDialogVisible = true
    }

    fun saveUnifiedDialog() {
        val caller = hmaCallerPackage.trim()
        if (caller.isEmpty() || hmaWriting || unifiedWriting || !hideListReadable) return
        if (!hmaConfigReadable) {
            val previousEntries = entries
            val currentEntry = previousEntries.firstOrNull { it.packageName.equals(caller, ignoreCase = true) }
            val updatedEntries = (if (currentEntry == null) {
                previousEntries + HideListEntry(caller, hideDevDraft, hideAppDraft)
            } else {
                previousEntries.map {
                    if (it.packageName.equals(caller, ignoreCase = true)) {
                        it.copy(hideDev = hideDevDraft, hideApp = hideAppDraft)
                    } else it
                }
            }).filter { it.hideDev || it.hideApp }.sortedBy { it.packageName.lowercase() }
            if (updatedEntries == previousEntries) {
                unifiedDialogVisible = false
                return
            }
            unifiedWriting = true
            unifiedSaveError = null
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val latestHide = readConfig(KaoriosFramework.KAORIOS_HIDE_DEV)
                        val hideRaw = latestHide.getOrNull()
                        if (latestHide.isFailure || !HideListSerializer.isWellFormed(hideRaw) ||
                            HideListSerializer.decode(hideRaw) != previousEntries) {
                            return@withContext null
                        }
                        writeHideList(HideListSerializer.encode(updatedEntries))
                    }
                    if (result?.valueWritten == true) {
                        entries = updatedEntries
                        unifiedDialogVisible = false
                        if (!result.success) context.toastGlobalWriteResult(result)
                    } else {
                        unifiedSaveError = R.string.fw_apply_fail
                    }
                } finally {
                    unifiedWriting = false
                }
            }
            return
        }
        val targets = hmaTargetPackages.filter { it.isNotBlank() }.distinct().sorted()
        val templates = hmaTemplateNames.filter { it in hmaConfig.templates || it in templateDrafts }.distinct().sorted()
        val currentEntry = entries.firstOrNull { it.packageName.equals(caller, ignoreCase = true) }
        val currentHideDev = currentEntry?.hideDev == true
        val currentHideApp = currentEntry?.hideApp == true
        val devChanged = currentHideDev != hideDevDraft
        val appChanged = currentHideApp != hideAppDraft
        val devValue = hideDevDraft
        val appValue = hideAppDraft
        val previousHma = hmaConfig
        val previousEntries = entries
        val pendingTemplates = templateDrafts
        val ruleKey = previousHma.scope.keys.firstOrNull { it.equals(caller, ignoreCase = true) } ?: caller
        val updatedScope = LinkedHashMap(previousHma.scope)
        val rule = hmaRuleDraft.copy(extraAppList = targets, applyTemplates = templates)
        if (ruleKey in updatedScope || rule != HmaAppRule()) updatedScope[ruleKey] = rule
        val updatedTemplates = LinkedHashMap(previousHma.templates)
        updatedTemplates.putAll(pendingTemplates)
        val updatedHma = previousHma.copy(scope = updatedScope, templates = updatedTemplates)
        val hmaChanged = updatedHma != previousHma
        val updatedEntries = if (devChanged || appChanged) {
            val previous = previousEntries.firstOrNull { it.packageName.equals(caller, ignoreCase = true) }
            (if (previous == null) previousEntries + HideListEntry(caller, devValue, appValue)
            else previousEntries.map { if (it.packageName.equals(caller, ignoreCase = true)) it.copy(hideDev = devValue, hideApp = appValue) else it })
                .filter { it.hideDev || it.hideApp }.sortedBy { it.packageName.lowercase() }
        } else previousEntries
        unifiedWriting = true
        unifiedSaveError = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val latestHide = readConfig(KaoriosFramework.KAORIOS_HIDE_DEV)
                    val latestHma = readConfig(KaoriosFramework.KAORIOS_HMA_CONFIG)
                    val hideRaw = latestHide.getOrNull()
                    val hmaRaw = latestHma.getOrNull()
                    if (latestHide.isFailure || latestHma.isFailure ||
                        !HideListSerializer.isWellFormed(hideRaw) ||
                        (!hmaRaw.isNullOrBlank() && !HmaConfigSerializer.isWellFormed(hmaRaw)) ||
                        HideListSerializer.decode(hideRaw) != previousEntries ||
                        (HmaConfigSerializer.decode(hmaRaw) ?: HmaConfig()) != previousHma
                    ) return@withContext Triple(false, false, null)
                    val hmaResult = if (hmaChanged) writeHmaConfig(HmaConfigSerializer.encode(updatedHma)) else null
                    if (hmaResult != null && !hmaResult.valueWritten) return@withContext Triple(false, false, hmaResult)
                    if (devChanged || appChanged) {
                        val hideResult = writeHideList(HideListSerializer.encode(updatedEntries))
                        if (!hideResult.valueWritten) {
                            val rollbackIncomplete = hmaResult?.valueWritten == true &&
                                !writeHmaConfig(hmaRaw.orEmpty()).valueWritten
                            return@withContext Triple(false, rollbackIncomplete, hideResult)
                        }
                        return@withContext Triple(true, false,
                            if (!hideResult.success) hideResult else hmaResult?.takeIf { !it.success })
                    }
                    Triple(true, false, hmaResult?.takeIf { !it.success })
                }
                if (result.first) {
                    hmaConfig = updatedHma
                    if (devChanged || appChanged) entries = updatedEntries
                    unifiedDialogVisible = false
                    result.third?.let { context.toastGlobalWriteResult(it) }
                } else {
                    unifiedSaveError = if (result.second) R.string.fw_apply_transaction_partial else R.string.fw_apply_fail
                    if (!(hideListReadable && hmaConfigReadable)) readAll(forceRefresh = true)
                }
            } finally {
                unifiedWriting = false
            }
        }
    }

    fun removeHmaRule(packageName: String) {
        val scope = LinkedHashMap(hmaConfig.scope)
        val key = scope.keys.firstOrNull { it.equals(packageName, ignoreCase = true) } ?: return
        scope.remove(key)
        persistHmaConfig(hmaConfig.copy(scope = scope))
    }

    fun removeAllRulesForApp(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty() || !hideListReadable || hmaWriting || unifiedWriting) return
        if (!hmaConfigReadable) {
            val currentEntries = entries
            val updatedEntries = currentEntries.filterNot { it.packageName.equals(pkg, ignoreCase = true) }
            if (updatedEntries == currentEntries) return
            unifiedWriting = true
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val latestHide = readConfig(KaoriosFramework.KAORIOS_HIDE_DEV)
                        val hideRaw = latestHide.getOrNull()
                        if (latestHide.isFailure || !HideListSerializer.isWellFormed(hideRaw) ||
                            HideListSerializer.decode(hideRaw) != currentEntries) {
                            return@withContext null
                        }
                        writeHideList(HideListSerializer.encode(updatedEntries))
                    }
                    if (result?.valueWritten == true) {
                        entries = updatedEntries
                        if (!result.success) context.toastGlobalWriteResult(result)
                    }
                } finally {
                    unifiedWriting = false
                }
            }
            return
        }
        val currentEntries = entries
        val currentHma = hmaConfig
        val updatedEntries = currentEntries.filterNot { it.packageName.equals(pkg, ignoreCase = true) }
        val updatedScope = LinkedHashMap(currentHma.scope).apply {
            keys.firstOrNull { it.equals(pkg, ignoreCase = true) }?.let { remove(it) }
        }
        val updatedInstallSpoof = currentHma.installSourceSpoof.filterNot { it.equals(pkg, ignoreCase = true) }
        val updatedHma = currentHma.copy(scope = updatedScope, installSourceSpoof = updatedInstallSpoof)

        val entriesChanged = updatedEntries != currentEntries
        val hmaChanged = updatedHma != currentHma
        if (!entriesChanged && !hmaChanged) return

        unifiedWriting = true
        unifiedSaveError = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val latestHide = readConfig(KaoriosFramework.KAORIOS_HIDE_DEV)
                    val latestHma = readConfig(KaoriosFramework.KAORIOS_HMA_CONFIG)
                    val hideRaw = latestHide.getOrNull()
                    val hmaRaw = latestHma.getOrNull()
                    if (latestHide.isFailure || latestHma.isFailure ||
                        !HideListSerializer.isWellFormed(hideRaw) ||
                        (!hmaRaw.isNullOrBlank() && !HmaConfigSerializer.isWellFormed(hmaRaw)) ||
                        HideListSerializer.decode(hideRaw) != currentEntries ||
                        (HmaConfigSerializer.decode(hmaRaw) ?: HmaConfig()) != currentHma
                    ) return@withContext Triple(false, false, null)

                    val updatedHmaRaw = if (HmaConfigSerializer.isEmpty(updatedHma)) "" else HmaConfigSerializer.encode(updatedHma)
                    val hmaResult = if (hmaChanged) {
                        writeHmaConfig(updatedHmaRaw)
                    } else null
                    if (hmaResult != null && !hmaResult.valueWritten) return@withContext Triple(false, false, hmaResult)
                    if (entriesChanged) {
                        val hideResult = writeHideList(HideListSerializer.encode(updatedEntries))
                        if (!hideResult.valueWritten) {
                            var rollbackIncomplete = false
                            if (hmaResult?.valueWritten == true) {
                                val currentHma = readConfig(KaoriosFramework.KAORIOS_HMA_CONFIG)
                                val currentRaw = currentHma.getOrNull()
                                val stillOurWrite = currentHma.isSuccess &&
                                    currentRaw == updatedHmaRaw &&
                                    (currentRaw.isNullOrBlank() || HmaConfigSerializer.isWellFormed(currentRaw)) &&
                                    (HmaConfigSerializer.decode(currentRaw) ?: HmaConfig()) == updatedHma
                                rollbackIncomplete = !stillOurWrite ||
                                    !writeHmaConfig(hmaRaw.orEmpty()).valueWritten
                            }
                            return@withContext Triple(false, rollbackIncomplete, hideResult)
                        }
                        Triple(true, false, if (!hideResult.success) hideResult else hmaResult?.takeIf { !it.success })
                    } else {
                        Triple(true, false, hmaResult?.takeIf { !it.success })
                    }
                }
                if (result.first) {
                    if (entriesChanged) entries = updatedEntries
                    if (hmaChanged) hmaConfig = updatedHma
                    result.third?.let { context.toastGlobalWriteResult(it) }
                } else {
                    unifiedSaveError = if (result.second) R.string.fw_apply_transaction_partial else R.string.fw_apply_fail
                    readAll(forceRefresh = true)
                }
            } finally {
                unifiedWriting = false
            }
        }
    }

    fun saveHmaTemplate() {
        val name = hmaTemplateDraftName.trim()
        val targets = hmaTargetPackages.filter { it.isNotBlank() }.distinct().sorted()
        if (name.isEmpty() || targets.isEmpty()) return
        templateDrafts = templateDrafts + (name to targets)
        hmaTemplateNames = (hmaTemplateNames + name).distinct().sorted()
        hmaTemplateDraftName = ""
        unifiedSubView = UnifiedDialogSubView.RULE_EDITOR
    }

    LaunchedEffect(Unit) {
        readAll()
        loadAppList(forceRefresh = false)
    }


    KaoriosScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.hide_features),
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
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (savedConfigRead && (!hideListReadable || !hmaConfigReadable)) {
                item {
                    Column {
                        Text(
                            text = stringResource(R.string.hide_features_read_failed),
                            style = KaoriosTheme.typography.bodyLarge,
                            color = KaoriosTheme.colorScheme.error
                        )
                        KaoriosOutlinedButton(onClick = { scope.launch { readAll() } }, enabled = !configReading && !hmaWriting) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }
            item {
                KaoriosCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.custom_rom_hide_title),
                                style = KaoriosTheme.typography.titleMedium,
                                color = KaoriosTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.custom_rom_hide_desc),
                                style = KaoriosTheme.typography.bodyMedium,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        KaoriosSwitch(
                            label = stringResource(R.string.custom_rom_hide_title),
                            checked = customRomHide,
                            enabled = !customRomHideWriting && !configReading,
                            onCheckedChange = {
                                haptic()
                                setCustomRomHide(it)
                            }
                        )
                    }
                }
            }
            if (!unifiedDialogVisible) {
                unifiedSaveError?.let { error ->
                    item {
                        Text(stringResource(error), color = KaoriosTheme.colorScheme.error,
                            style = KaoriosTheme.typography.bodySmall)
                    }
                }
            }
            item {
                UnifiedHideFeaturesCard(
                    // Legacy hide-devlist edits stay available when only the
                    // HMA config is unreadable; every save requires readable legacy rules.
                    enabled = hideListReadable && !hmaWriting && !unifiedWriting && !configReading,
                    readable = hmaConfigReadable && hideListReadable,
                    rules = hmaConfig.scope,
                    hideListEntries = entries,
                    appGroups = appGroups,
                    appEntryMap = appEntryMap,
                    isLoading = appPickerLoading,
                    onOpenUnifiedDialog = ::openUnifiedDialog,
                    onRemoveAllRules = ::removeAllRulesForApp
                )
            }
            item { Spacer(modifier = Modifier.height(112.dp)) }
        }
    }

    if (unifiedDialogVisible) {
        val caller = appEntryMap[hmaCallerPackage.lowercase()]
        val installerSpoofChecked = hmaRuleDraft.hideInstallationSource &&
            hmaRuleDraft.hideSystemInstallationSource && hmaRuleDraft.excludeTargetInstallationSource
        KaoriosDialog(
            scrollableText = false,
            onDismissRequest = {
                if (!unifiedWriting) {
                    if (unifiedSubView != UnifiedDialogSubView.RULE_EDITOR) {
                        unifiedSubView = UnifiedDialogSubView.RULE_EDITOR
                    } else {
                        unifiedDialogVisible = false
                    }
                }
            },
            title = {
                Text(
                    stringResource(
                        when (unifiedSubView) {
                            UnifiedDialogSubView.RULE_EDITOR -> R.string.hma_hide_edit_title
                            UnifiedDialogSubView.TARGET_PICKER -> R.string.hma_hide_pick_targets_title
                            UnifiedDialogSubView.SAVE_TEMPLATE -> R.string.hma_hide_save_template
                        }
                    )
                )
            },
            text = {
                when (unifiedSubView) {
                    UnifiedDialogSubView.RULE_EDITOR -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val icon = caller?.appIcon
                                if (icon != null) {
                                    AsyncImage(
                                        model = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Apps,
                                        contentDescription = null,
                                        modifier = Modifier.size(36.dp),
                                        tint = KaoriosTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = caller?.appLabel ?: hmaCallerPackage,
                                        style = KaoriosTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hmaCallerPackage,
                                        style = KaoriosTheme.typography.bodySmall,
                                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.hma_installer_spoof),
                                    style = KaoriosTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                KaoriosSwitch(
                                    label = stringResource(R.string.hma_installer_spoof),
                                    checked = installerSpoofChecked,
                                    enabled = hmaConfigReadable && !unifiedWriting,
                                    onCheckedChange = { checked ->
                                        hmaRuleDraft = hmaRuleDraft.copy(
                                            hideInstallationSource = checked,
                                            hideSystemInstallationSource = checked,
                                            excludeTargetInstallationSource = checked
                                        )
                                    }
                                )
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.hide_dev_card_title),
                                    style = KaoriosTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                KaoriosSwitch(
                                    label = stringResource(R.string.hide_dev_card_title),
                                    checked = hideDevDraft,
                                    enabled = !unifiedWriting,
                                    onCheckedChange = { hideDevDraft = it }
                                )
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.hide_app_card_title),
                                    style = KaoriosTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                KaoriosSwitch(
                                    label = stringResource(R.string.hide_app_card_title),
                                    checked = hideAppDraft,
                                    enabled = !unifiedWriting,
                                    onCheckedChange = { hideAppDraft = it }
                                )
                            }
                            if (hmaConfigReadable) {
                                Text(stringResource(R.string.hma_hide_targets), style = KaoriosTheme.typography.labelLarge)
                            }
                            Column(
                                modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp, max = 180.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (hmaConfigReadable) {
                                if (hmaTargetPackages.isEmpty()) {
                                    Text(stringResource(R.string.hma_hide_targets_empty), color = KaoriosTheme.colorScheme.onSurfaceVariant)
                                }
                                hmaTargetPackages.forEach { target ->
                                    HideFeatureRow(
                                        packageName = target,
                                        appItem = appEntryMap[target.lowercase()],
                                        enabled = !unifiedWriting,
                                        onRemove = { hmaTargetPackages = hmaTargetPackages - target }
                                    )
                                }
                            }
                        }
                        if (hmaConfigReadable) KaoriosOutlinedButton(onClick = {
                            targetPickerSelection = hmaTargetPackages.toSet()
                            unifiedSubView = UnifiedDialogSubView.TARGET_PICKER
                        }, modifier = Modifier.fillMaxWidth(), enabled = !unifiedWriting) {
                            Icon(Icons.Default.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.hma_hide_add_target))
                        }
                        Spacer(Modifier.height(8.dp))
                        if (hmaConfigReadable) {
                            KaoriosOutlinedButton(onClick = {
                                hmaTemplateDraftName = ""
                                unifiedSubView = UnifiedDialogSubView.SAVE_TEMPLATE
                            }, modifier = Modifier.fillMaxWidth(), enabled = !unifiedWriting) {
                                Text(stringResource(R.string.hma_hide_save_template))
                            }
                        }
                        val availableTemplates = if (hmaConfigReadable) (hmaConfig.templates.keys + templateDrafts.keys).distinct().sorted() else emptyList()
                        if (availableTemplates.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.hma_hide_templates), style = KaoriosTheme.typography.labelLarge)
                            availableTemplates.forEach { name ->
                                KaoriosOutlinedButton(
                                    onClick = {
                                        hmaTemplateNames = if (name in hmaTemplateNames) hmaTemplateNames - name else hmaTemplateNames + name
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !unifiedWriting
                                ) {
                                    if (name in hmaTemplateNames) {
                                        Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(8.dp))
                                    }
                                    Text(name)
                                }
                            }
                        }
                        unifiedSaveError?.let { error ->
                            Text(stringResource(error), color = KaoriosTheme.colorScheme.error,
                                style = KaoriosTheme.typography.bodySmall)
                        }
                    }
                }
                UnifiedDialogSubView.TARGET_PICKER -> {
                    AppPickerContent(
                        appGroups = appGroups,
                        isLoading = appPickerLoading,
                        onRefresh = {
                            scope.launch { loadAppList(forceRefresh = true) }
                        },
                        multiSelect = true,
                        selectedPackages = targetPickerSelection,
                        onSelectionChange = { targetPickerSelection = it }
                    )
                }
                UnifiedDialogSubView.SAVE_TEMPLATE -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KaoriosTextField(
                            value = hmaTemplateDraftName,
                            onValueChange = { hmaTemplateDraftName = it.take(64) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.hma_hide_template_name)) },
                            singleLine = true
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (unifiedSubView) {
                UnifiedDialogSubView.RULE_EDITOR -> {
                    KaoriosTextButton(
                        text = stringResource(R.string.fw_save_button),
                        enabled = !hmaWriting && !unifiedWriting && hideListReadable,
                        onClick = { saveUnifiedDialog() }
                    )
                }
                UnifiedDialogSubView.TARGET_PICKER -> {
                    KaoriosTextButton(
                        text = stringResource(R.string.fw_apply_selection),
                        onClick = {
                            hmaTargetPackages = targetPickerSelection.filter { it.isNotBlank() }.distinct().sorted()
                            unifiedSubView = UnifiedDialogSubView.RULE_EDITOR
                        }
                    )
                }
                UnifiedDialogSubView.SAVE_TEMPLATE -> {
                    KaoriosTextButton(
                        text = stringResource(R.string.hma_hide_template_save),
                        onClick = { saveHmaTemplate() }
                    )
                }
            }
        },
        dismissButton = {
            when (unifiedSubView) {
                UnifiedDialogSubView.RULE_EDITOR -> {
                    KaoriosTextButton(
                        text = stringResource(R.string.cancel),
                        enabled = !unifiedWriting,
                        onClick = { unifiedDialogVisible = false }
                    )
                }
                UnifiedDialogSubView.TARGET_PICKER,
                UnifiedDialogSubView.SAVE_TEMPLATE -> {
                    KaoriosTextButton(
                        text = stringResource(R.string.cancel),
                        onClick = { unifiedSubView = UnifiedDialogSubView.RULE_EDITOR }
                    )
                }
            }
        }
    )
}
}

private enum class UnifiedDialogSubView { RULE_EDITOR, TARGET_PICKER, SAVE_TEMPLATE }

@Composable
private fun UnifiedHideFeaturesCard(
    enabled: Boolean,
    readable: Boolean,
    rules: Map<String, HmaAppRule>,
    hideListEntries: List<HideListEntry>,
    appGroups: InstalledAppGroups?,
    appEntryMap: Map<String, InstalledAppItem>,
    isLoading: Boolean,
    onOpenUnifiedDialog: (String) -> Unit,
    onRemoveAllRules: (String) -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    var callerSearch by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(2) }

    val userApps = appGroups?.userApps ?: emptyList()
    val systemApps = appGroups?.systemApps ?: emptyList()

    val rulesByLowerPkg = remember(rules) {
        buildMap<String, HmaAppRule>(rules.size) {
            rules.forEach { (k, v) -> put(k.lowercase(), v) }
        }
    }
    val hideEntriesByLowerPkg = remember(hideListEntries) {
        buildMap<String, HideListEntry>(hideListEntries.size) {
            hideListEntries.forEach { put(it.packageName.lowercase(), it) }
        }
    }

    fun isConfigured(packageName: String): Boolean {
        val lower = packageName.lowercase()
        val hasRule = rulesByLowerPkg.containsKey(lower)
        val hideEntry = hideEntriesByLowerPkg[lower]
        val hasHideListEntry = hideEntry != null && (hideEntry.hideDev || hideEntry.hideApp)
        return hasRule || hasHideListEntry
    }

    val configuredCount = remember(rules, hideListEntries, userApps, systemApps) {
        val packages = ((userApps + systemApps).map { it.packageName } + rules.keys + hideListEntries.map { it.packageName }).distinctBy { it.lowercase() }
        packages.count { isConfigured(it) }
    }

    val allCallers = remember(appGroups, rules, hideListEntries) {
        val combined = mutableListOf<InstalledAppItem>()
        val existingPkgs = mutableSetOf<String>()
        (userApps + systemApps).forEach { app ->
            if (existingPkgs.add(app.packageName.lowercase())) combined.add(app)
        }
        (rules.keys + hideListEntries.map { it.packageName }).forEach { pkg ->
            if (existingPkgs.add(pkg.lowercase())) {
                combined.add(InstalledAppItem(packageName = pkg, appLabel = pkg, appIcon = null, isSystemApp = false))
            }
        }
        combined.sortedWith(
            compareByDescending<InstalledAppItem> { app ->
                isConfigured(app.packageName)
            }.thenBy { it.appLabel.lowercase() }
        )
    }

    val filteredCallers = remember(allCallers, callerSearch, filterTab, rules, hideListEntries) {
        val q = callerSearch.trim()
        allCallers.filter { app ->
            val matchesSearch = q.isEmpty() ||
                app.appLabel.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true)
            val matchesTab = when (filterTab) {
                1 -> isConfigured(app.packageName)
                // Configured apps stay listed so an existing system-app rule is never
                // hidden behind a tab the user has to guess.
                2 -> !app.isSystemApp || isConfigured(app.packageName)
                3 -> app.isSystemApp
                else -> true
            }
            matchesSearch && matchesTab
        }
    }

    KaoriosCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.hma_hide_card_title),
                style = KaoriosTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = KaoriosTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.hma_hide_card_desc),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
            if (!readable) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.hide_features_read_failed),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(12.dp))
            KaoriosDivider(color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(8.dp))

            KaoriosTextField(
                value = callerSearch,
                onValueChange = { callerSearch = it },
                modifier = Modifier.fillMaxWidth().testTag("hide-dev-caller-search"),
                enabled = enabled,
                label = { Text(stringResource(R.string.hma_direct_search_hint)) },
                singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KaoriosChip(
                    selected = filterTab == 0,
                    onClick = { haptic(); filterTab = 0 },
                    label = { Text(stringResource(R.string.hma_direct_filter_all)) }
                )
                KaoriosChip(
                    selected = filterTab == 1,
                    onClick = { haptic(); filterTab = 1 },
                    label = { Text(stringResource(R.string.hma_direct_filter_configured, configuredCount)) }
                )
                KaoriosChip(
                    selected = filterTab == 2,
                    onClick = { haptic(); filterTab = 2 },
                    label = { Text(stringResource(R.string.hma_direct_filter_user)) }
                )
                KaoriosChip(
                    selected = filterTab == 3,
                    onClick = { haptic(); filterTab = 3 },
                    label = { Text(stringResource(R.string.hma_direct_filter_system)) }
                )
            }
            Spacer(Modifier.height(8.dp))

            if (isLoading && allCallers.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    KaoriosProgressIndicator()
                }
            } else if (filteredCallers.isEmpty()) {
                Text(
                    text = stringResource(R.string.hma_hide_empty),
                    style = KaoriosTheme.typography.bodyMedium,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(
                        count = filteredCallers.size,
                        key = { index -> filteredCallers[index].packageName }
                    ) { index ->
                        val app = filteredCallers[index]
                        val lowerPkg = app.packageName.lowercase()
                        val rule = rulesByLowerPkg[lowerPkg]
                        val hideEntry = hideEntriesByLowerPkg[lowerPkg]
                        val configured = rule != null || (hideEntry != null && (hideEntry.hideDev || hideEntry.hideApp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) {
                                    haptic()
                                    onOpenUnifiedDialog(app.packageName)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val icon = app.appIcon ?: appEntryMap[app.packageName.lowercase()]?.appIcon
                            if (icon != null) {
                                AsyncImage(
                                    model = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp),
                                    tint = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appLabel,
                                    style = KaoriosTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (configured) {
                                    val summaryParts = mutableListOf<String>()
                                    if (hideEntry?.hideDev == true) summaryParts.add(stringResource(R.string.hide_dev_card_title))
                                    if (hideEntry?.hideApp == true) summaryParts.add(stringResource(R.string.hide_app_card_title))
                                    if (rule != null) {
                                        if (rule.extraAppList.isNotEmpty() || rule.applyTemplates.isNotEmpty()) {
                                            summaryParts.add(stringResource(
                                                R.string.hma_hide_rule_summary,
                                                rule.extraAppList.size,
                                                rule.applyTemplates.size
                                            ))
                                        }
                                        summaryParts.add(stringResource(
                                            R.string.hma_installer_rule_summary,
                                            stringResource(if (rule.hideInstallationSource) R.string.advanced_state_on else R.string.advanced_state_off)
                                        ))
                                    }
                                    Text(
                                        text = if (summaryParts.isNotEmpty()) summaryParts.joinToString(" · ") else app.packageName,
                                        style = KaoriosTheme.typography.bodySmall,
                                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Text(
                                        text = app.packageName,
                                        style = KaoriosTheme.typography.bodySmall,
                                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            if (configured) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (hideEntry?.hideDev == true) {
                                        KaoriosSurface(
                                            shape = KaoriosTheme.shapes.small,
                                            color = KaoriosTheme.colorScheme.secondaryContainer,
                                            contentColor = KaoriosTheme.colorScheme.onSecondaryContainer
                                        ) {
                                            Text(
                                                text = "Dev",
                                                style = KaoriosTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (hideEntry?.hideApp == true) {
                                        KaoriosSurface(
                                            shape = KaoriosTheme.shapes.small,
                                            color = KaoriosTheme.colorScheme.tertiaryContainer,
                                            contentColor = KaoriosTheme.colorScheme.onTertiaryContainer
                                        ) {
                                            Text(
                                                text = "App",
                                                style = KaoriosTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (rule?.hideInstallationSource == true) {
                                        KaoriosSurface(
                                            shape = KaoriosTheme.shapes.small,
                                            color = KaoriosTheme.colorScheme.surfaceVariant,
                                            contentColor = KaoriosTheme.colorScheme.onSurfaceVariant
                                        ) {
                                            Text(
                                                text = "Install",
                                                style = KaoriosTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if ((rule?.extraAppList?.size ?: 0) > 0) {
                                        KaoriosSurface(
                                            shape = KaoriosTheme.shapes.small,
                                            color = KaoriosTheme.colorScheme.primaryContainer,
                                            contentColor = KaoriosTheme.colorScheme.onPrimaryContainer
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    R.string.hma_direct_configured_badge,
                                                    rule?.extraAppList?.size ?: 0
                                                ),
                                                style = KaoriosTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                KaoriosIconButton(
                                    onClick = {
                                        haptic()
                                        onRemoveAllRules(app.packageName)
                                    },
                                    enabled = enabled,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.hide_features_remove),
                                        modifier = Modifier.size(18.dp),
                                        tint = KaoriosTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.hma_direct_not_configured),
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(end = 4.dp)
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
private fun HideFeatureRow(
    packageName: String,
    appItem: InstalledAppItem?,
    enabled: Boolean,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            val icon = appItem?.appIcon
            if (icon != null) {
                AsyncImage(
                    model = icon,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Apps,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = appItem?.appLabel ?: packageName,
                style = KaoriosTheme.typography.bodyMedium,
                color = KaoriosTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (appItem != null) {
                Text(
                    text = packageName,
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        KaoriosIconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = stringResource(R.string.hide_features_remove),
                modifier = Modifier.size(20.dp),
                tint = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
