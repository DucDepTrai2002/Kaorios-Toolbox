package com.kousei.kaorios.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.system.AweYukiStatusSnapshot
import com.kousei.kaorios.system.KsuManagerControl
import com.kousei.kaorios.system.KsuModuleActionHelper
import com.kousei.kaorios.system.KsuModuleItem
import com.kousei.kaorios.system.KsuSuperuserApp
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosChip
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosDivider
import com.kousei.kaorios.ui.components.KaoriosIconButton
import com.kousei.kaorios.ui.components.KaoriosOutlinedButton
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosSurface
import com.kousei.kaorios.ui.components.KaoriosSwitch
import com.kousei.kaorios.ui.components.KaoriosTextButton
import com.kousei.kaorios.ui.components.KaoriosTextField
import com.kousei.kaorios.ui.components.KaoriosTopBar
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.webui.KsuWebUIActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun KernelManagerScreen(
    systemManager: SystemManager,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()

    var selectedTab by remember { mutableIntStateOf(0) }
    var ksudReady by remember { mutableStateOf<Boolean?>(null) }
    var aweYukiStatus by remember { mutableStateOf<AweYukiStatusSnapshot?>(null) }
    var loading by remember { mutableStateOf(false) }

    var hideSelinux by remember { mutableStateOf<Boolean?>(null) }
    var kernelUmount by remember { mutableStateOf<Boolean?>(null) }
    var adbRoot by remember { mutableStateOf<Boolean?>(null) }

    var modules by remember { mutableStateOf<List<KsuModuleItem>>(emptyList()) }
    var superuserApps by remember { mutableStateOf<List<KsuSuperuserApp>>(emptyList()) }
    var suSearch by remember { mutableStateOf("") }
    var suOnlyRoot by remember { mutableStateOf(false) }
    var installLog by remember { mutableStateOf<String?>(null) }
    var runningActionModule by remember { mutableStateOf<KsuModuleItem?>(null) }
    var lastWebUiClickTime by remember { mutableStateOf(0L) }

    suspend fun reloadAll() {
        if (loading) return
        loading = true
        try {
            val (available, ipcStatus) = withContext(Dispatchers.IO) {
                val status = KsuManagerControl.getAweYukiStatus(freshProbe = true)
                val ready = KsuManagerControl.isKsudAvailable()
                ready to status
            }
            aweYukiStatus = ipcStatus
            ksudReady = available
            if (available) {
                val (features, mods, apps) = withContext(Dispatchers.IO) {
                    val f1 = KsuManagerControl.getFeature("selinux_hide")
                    val f2 = KsuManagerControl.getFeature("kernel_umount")
                    val f3 = KsuManagerControl.getFeature("adb_root")
                    val m = KsuManagerControl.listModules(context)
                    val a = KsuManagerControl.listSuperuserApps(context)
                    Triple(Triple(f1, f2, f3), m, a)
                }
                hideSelinux = features.first
                kernelUmount = features.second
                adbRoot = features.third
                modules = mods
                superuserApps = apps
            }
        } finally {
            loading = false
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            try {
                val (ok, log) = withContext(Dispatchers.IO) {
                    val tmp = KsuManagerControl.copyUriToTempZip(context, uri)
                        ?: return@withContext false to "Không đọc được file ZIP"
                    val res = KsuManagerControl.installModuleZip(tmp.absolutePath)
                    tmp.delete()
                    res
                }
                installLog = log.ifBlank { if (ok) "Cài đặt thành công (khởi động lại để áp dụng)" else "Cài đặt thất bại" }
                if (ok) reloadAll()
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { reloadAll() }

    runningActionModule?.let { actionMod ->
        ModuleActionExecutionDialog(
            module = actionMod,
            onDismiss = { runningActionModule = null },
            onCompleted = { scope.launch { reloadAll() } }
        )
    }

    installLog?.let { logText ->
        KaoriosDialog(
            onDismissRequest = { installLog = null },
            title = { Text("Kết quả thực thi") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = logText,
                        style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = KaoriosTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                KaoriosTextButton(onClick = { installLog = null }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    IntegrityPage(
        topBar = {
            KaoriosTopBar(
                title = "Root Kernel Manager",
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
                        enabled = !loading,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (loading) {
                            KaoriosProgressIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            )
        }
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosChip(selected = selectedTab == 0, onClick = { haptic(); selectedTab = 0 }, label = { Text("Kernel") })
                KaoriosChip(selected = selectedTab == 1, onClick = { haptic(); selectedTab = 1 }, label = { Text("Module (${modules.size})") })
                KaoriosChip(selected = selectedTab == 2, onClick = { haptic(); selectedTab = 2 }, label = { Text("Superuser") })
            }
        }

        aweYukiStatus?.let { status ->
            item {
                KaoriosCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "AweYukiSU IPC (${status.availability})",
                            style = KaoriosTheme.typography.titleSmall,
                            color = if (status.isReady) KaoriosTheme.colorScheme.primary else KaoriosTheme.colorScheme.error
                        )
                        Text(
                            text = "Helper: ${status.helperVersion.ifBlank { "unknown" }} · ModuleLoaded: ${status.moduleLoaded} · Hooked: ${status.processHooked} · Gen: ${status.appliedGeneration}",
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                        if (status.supportedOperations.isNotEmpty()) {
                            Text(
                                text = "Capabilities: ${status.supportedOperations.joinToString(", ")}",
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (ksudReady == false) {
            item {
                KaoriosCard {
                    Column(Modifier.padding(16.dp)) {
                        Text("Không tìm thấy AweYukiSU IPC / ksud", style = KaoriosTheme.typography.titleSmall, color = KaoriosTheme.colorScheme.error)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Cần cài đặt AweYukiSU (kèm companion allowlist) hoặc KernelSU và cấp quyền Root cho Kaorios Toolbox.",
                            style = KaoriosTheme.typography.bodySmall,
                            color = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (selectedTab == 0) {
            item {
                KaoriosCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Tính năng Kernel (AweYukiSU)", style = KaoriosTheme.typography.titleSmall, color = KaoriosTheme.colorScheme.primary)
                        KernelFeatureSwitchRow(
                            title = "Hide SELinux (selinux_hide)",
                            desc = "Ẩn trạng thái /sys/fs/selinux đối với ứng dụng người dùng",
                            checked = hideSelinux ?: false,
                            enabled = hideSelinux != null && !loading,
                            onCheckedChange = { v ->
                                scope.launch {
                                    val (ok, msg) = withContext(Dispatchers.IO) { KsuManagerControl.setFeature("selinux_hide", v) }
                                    if (ok) hideSelinux = v else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        KaoriosDivider()
                        KernelFeatureSwitchRow(
                            title = "Umount Module (kernel_umount)",
                            desc = "Tự động gỡ mount module trong nhân đối với các app không cấp root",
                            checked = kernelUmount ?: false,
                            enabled = kernelUmount != null && !loading,
                            onCheckedChange = { v ->
                                scope.launch {
                                    val (ok, msg) = withContext(Dispatchers.IO) { KsuManagerControl.setFeature("kernel_umount", v) }
                                    if (ok) kernelUmount = v else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        KaoriosDivider()
                        KernelFeatureSwitchRow(
                            title = "ADB Root (adb_root)",
                            desc = "Cho phép adbd chạy với quyền root mặc định",
                            checked = adbRoot ?: false,
                            enabled = adbRoot != null && !loading,
                            onCheckedChange = { v ->
                                scope.launch {
                                    val (ok, msg) = withContext(Dispatchers.IO) { KsuManagerControl.setFeature("adb_root", v) }
                                    if (ok) adbRoot = v else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        } else if (selectedTab == 1) {
            item {
                KaoriosOutlinedButton(
                    onClick = {
                        haptic()
                        zipPicker.launch("application/zip")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cài đặt Module từ ZIP")
                }
            }
            items(modules, key = { it.id }) { mod ->
                KaoriosCard {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (mod.banner.isNotBlank()) {
                            coil.compose.AsyncImage(
                                model = mod.banner,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.Black.copy(alpha = 0.50f),
                                            1f to Color.Black.copy(alpha = 0.85f)
                                        )
                                    )
                            )
                        }
                        Column(Modifier.padding(16.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        mod.name,
                                        style = KaoriosTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (mod.banner.isNotBlank()) Color.White else KaoriosTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${mod.version} · ${mod.author}",
                                        style = KaoriosTheme.typography.bodySmall,
                                        color = if (mod.banner.isNotBlank()) Color.White.copy(alpha = 0.78f) else KaoriosTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                KaoriosSwitch(
                                    checked = mod.enabled,
                                    enabled = !mod.remove && !loading,
                                    onCheckedChange = { v ->
                                        scope.launch {
                                            val (ok, msg) = withContext(Dispatchers.IO) { KsuManagerControl.setModuleEnabled(mod.dirId, v) }
                                            if (ok) reloadAll() else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                            if (mod.description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    mod.description,
                                    style = KaoriosTheme.typography.bodySmall,
                                    color = if (mod.banner.isNotBlank()) Color.White.copy(alpha = 0.85f) else KaoriosTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (mod.hasAction) {
                                    CompactModuleIconButton(
                                        icon = Icons.Default.PlayArrow,
                                        contentDescription = "Action",
                                        enabled = mod.enabled && !mod.remove && runningActionModule == null,
                                        onClick = {
                                            haptic()
                                            runningActionModule = mod
                                        }
                                    )
                                }
                                if (mod.hasWebUi) {
                                    CompactModuleIconButton(
                                        icon = Icons.Default.Language,
                                        contentDescription = "WebUI",
                                        enabled = mod.enabled && !mod.remove,
                                        onClick = {
                                            val now = System.currentTimeMillis()
                                            if (now - lastWebUiClickTime < 600L) return@CompactModuleIconButton
                                            lastWebUiClickTime = now
                                            haptic()
                                            runCatching {
                                                context.startActivity(KsuWebUIActivity.createIntent(context, mod))
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    "Không mở được WebUI: ${err.message ?: err.javaClass.simpleName}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                }
                                if (mod.donate.isNotBlank()) {
                                    CompactModuleIconButton(
                                        icon = Icons.Default.AttachMoney,
                                        contentDescription = "Donate",
                                        onClick = {
                                            haptic()
                                            val normalizedUrl = KsuModuleActionHelper.normalizeDonateUrl(mod.donate)
                                            if (normalizedUrl == null) {
                                                clipboardManager.setText(AnnotatedString(mod.donate))
                                                Toast.makeText(
                                                    context,
                                                    "Link donate không hợp lệ, đã sao chép: ${mod.donate}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@CompactModuleIconButton
                                            }
                                            val opened = runCatching {
                                                uriHandler.openUri(normalizedUrl)
                                            }.recoverCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                                                    addCategory(Intent.CATEGORY_BROWSABLE)
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                context.startActivity(intent)
                                            }.isSuccess
                                            if (!opened) {
                                                clipboardManager.setText(AnnotatedString(normalizedUrl))
                                                Toast.makeText(
                                                    context,
                                                    "Không tìm thấy ứng dụng mở liên kết, đã sao chép: $normalizedUrl",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                CompactModuleIconButton(
                                    icon = if (mod.remove) Icons.Default.Undo else Icons.Default.DeleteOutline,
                                    contentDescription = if (mod.remove) "Hoàn tác gỡ" else "Gỡ bỏ",
                                    enabled = !loading,
                                    onClick = {
                                        haptic()
                                        scope.launch {
                                            val (ok, msg) = withContext(Dispatchers.IO) {
                                                if (mod.remove) KsuManagerControl.undoUninstallModule(mod.dirId)
                                                else KsuManagerControl.uninstallModule(mod.dirId)
                                            }
                                            if (ok) reloadAll() else Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val rootCount = superuserApps.count { it.rootGranted }
            val filteredSu = superuserApps.filter { app ->
                val q = suSearch.trim()
                val matchesQuery = q.isEmpty() ||
                    app.label.contains(q, ignoreCase = true) ||
                    app.packageName.contains(q, ignoreCase = true)
                val matchesFilter = !suOnlyRoot || app.rootGranted
                matchesQuery && matchesFilter
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KaoriosTextField(
                        value = suSearch,
                        onValueChange = { suSearch = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Tìm ứng dụng...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (suSearch.isNotEmpty()) {
                                KaoriosIconButton(onClick = { suSearch = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = null)
                                }
                            }
                        },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KaoriosChip(
                            selected = !suOnlyRoot,
                            onClick = { haptic(); suOnlyRoot = false },
                            label = { Text("Tất cả (${superuserApps.size})") }
                        )
                        KaoriosChip(
                            selected = suOnlyRoot,
                            onClick = { haptic(); suOnlyRoot = true },
                            label = { Text("Đã cấp Root ($rootCount)") }
                        )
                    }
                }
            }
            items(filteredSu, key = { it.packageName }) { app ->
                val appIcon = remember(app.packageName) {
                    runCatching { context.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
                }
                KaoriosCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (appIcon != null) {
                            coil.compose.AsyncImage(
                                model = appIcon,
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
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = KaoriosTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${app.packageName} · UID ${app.uid}",
                                style = KaoriosTheme.typography.bodySmall,
                                color = KaoriosTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        KaoriosSurface(
                            shape = KaoriosTheme.shapes.small,
                            color = if (app.rootGranted) {
                                KaoriosTheme.colorScheme.primaryContainer
                            } else {
                                KaoriosTheme.colorScheme.surfaceVariant
                            },
                            contentColor = if (app.rootGranted) {
                                KaoriosTheme.colorScheme.onPrimaryContainer
                            } else {
                                KaoriosTheme.colorScheme.onSurfaceVariant
                            }
                        ) {
                            Text(
                                text = if (app.rootGranted) "ROOT" else if (app.umountEnabled) "UMOUNT" else "DEFAULT",
                                style = KaoriosTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactModuleIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tonalColors = ButtonDefaults.filledTonalButtonColors()
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) tonalColors.containerColor.copy(alpha = 0.92f) else tonalColors.disabledContainerColor,
        contentColor = if (enabled) tonalColors.contentColor else tonalColors.disabledContentColor,
        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun KernelFeatureSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = KaoriosTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(desc, style = KaoriosTheme.typography.bodySmall, color = KaoriosTheme.colorScheme.onSurfaceVariant)
        }
        KaoriosSwitch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ModuleActionExecutionDialog(
    module: KsuModuleItem,
    onDismiss: () -> Unit,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scrollState = rememberScrollState()
    var running by remember(module.dirId) { mutableStateOf(true) }
    var outputText by remember(module.dirId) { mutableStateOf("") }
    var exitCode by remember(module.dirId) { mutableStateOf<Int?>(null) }

    BackHandler(enabled = running) {}

    LaunchedEffect(module.dirId) {
        val lineChannel = Channel<String>(Channel.UNLIMITED)
        val collector = launch {
            val sb = StringBuilder()
            for (line in lineChannel) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(line)
                outputText = sb.toString()
            }
        }
        var finalCode = -1
        try {
            val result = withContext(Dispatchers.IO) {
                try {
                    KsuManagerControl.runModuleActionStreaming(
                        moduleDirId = module.dirId,
                        onStdout = { line -> lineChannel.trySend(line) },
                        onStderr = { line -> lineChannel.trySend("[stderr] $line") }
                    )
                } finally {
                    lineChannel.close()
                }
            }
            collector.join()
            finalCode = result.exitCode
        } catch (ce: CancellationException) {
            lineChannel.close()
            throw ce
        } catch (t: Throwable) {
            lineChannel.close()
            collector.join()
            val msg = t.message ?: t.javaClass.simpleName
            outputText = if (outputText.isBlank()) msg else "$outputText\n$msg"
        } finally {
            exitCode = finalCode
            running = false
            onCompleted()
        }
    }

    LaunchedEffect(outputText) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    KaoriosDialog(
        onDismissRequest = { if (!running) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (running) {
                    KaoriosProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                Text(
                    text = "${module.name} · Action",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 340.dp)
                        .verticalScroll(scrollState)
                ) {
                    val display = when {
                        outputText.isNotBlank() -> outputText
                        running -> "Đang chạy action.sh cho ${module.dirId}..."
                        else -> "Đã thực thi action (exit ${exitCode ?: 0})."
                    }
                    Text(
                        text = display,
                        style = KaoriosTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = KaoriosTheme.colorScheme.onSurface
                    )
                }
                if (!running && exitCode != null) {
                    Text(
                        text = if (exitCode == 0) "Hoàn tất (exit 0)" else "Thất bại (exit $exitCode)",
                        style = KaoriosTheme.typography.labelMedium,
                        color = if (exitCode == 0) KaoriosTheme.colorScheme.primary else KaoriosTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(
                enabled = !running,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.close))
            }
        },
        dismissButton = {
            if (outputText.isNotBlank()) {
                KaoriosTextButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(outputText))
                        Toast.makeText(
                            context,
                            context.getString(R.string.copied_to_clipboard),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(stringResource(android.R.string.copy))
                }
            }
        }
    )
}
