package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.glass.GlassCard
import com.kousei.kaorios.util.BatteryInfo
import com.kousei.kaorios.util.CpuInfo
import com.kousei.kaorios.util.HardwareInfo
import com.kousei.kaorios.util.RamInfo
import com.kousei.kaorios.util.StorageInfo
import com.kousei.framework.KaoriosFramework

/**
 * HyperOS-style Home: gradient + logo là lớp nền cố định; các thẻ cuộn phía trên và có thể kéo lên che chữ.
 * Không vẽ thêm lớp nền riêng — để [GlassSurface] của layout cha hiện đúng như Tools/Settings.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeHyperAboutScreen(systemManager: SystemManager, settingsManager: SettingsManager) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scroll = rememberScrollState()

    val hw0 = HomeSessionCache.hardware
    var ram by remember { mutableStateOf(hw0?.ram ?: RamInfo(0, 0)) }
    var storage by remember { mutableStateOf(hw0?.storage ?: StorageInfo(0, 0)) }
    var battery by remember { mutableStateOf(hw0?.battery ?: BatteryInfo(0, false, 0, 0)) }
    var cpu by remember { mutableStateOf(hw0?.cpu ?: CpuInfo(0, 0)) }
    var socManufacturer by remember { mutableStateOf(hw0?.socManufacturer ?: "—") }
    LaunchedEffect(Unit) {
        HomeSessionCache.ensureHardwareAsync(context)
        HomeSessionCache.hardware?.let {
            ram = it.ram
            storage = it.storage
            battery = it.battery
            cpu = it.cpu
            socManufacturer = it.socManufacturer
        }
    }

    val deviceNameDefault = systemManager.getDeviceInfo("marketname")
    val displayDeviceName = settingsManager.customDeviceName.ifBlank { deviceNameDefault }
    val chip = remember(socManufacturer) { HardwareInfo.getSocModel() }
    val storageFree = HardwareInfo.formatBytes(storage.availableBytes)
    val storageTotal = HardwareInfo.formatBytes(storage.totalBytes)
    val ramFree = HardwareInfo.formatBytes(ram.availableBytes)
    val ramTotal = HardwareInfo.formatBytes(ram.totalBytes)
    val display = remember { HardwareInfo.getDisplay(context) }
    val resolution =
        if (display.widthPx > 0 && display.heightPx > 0) "${display.widthPx} × ${display.heightPx}" else "—"
    val chargingLabel =
        if (battery.charging) stringResource(R.string.hw_battery_charging)
        else stringResource(R.string.hw_battery_not_charging)
    val batteryValue = "${battery.level}% · $chargingLabel"
    val cpuValue =
        stringResource(R.string.hw_cpu_details, cpu.cores, HardwareInfo.formatFrequencyMhz(cpu.maxFreqMhz))

    var showNameDialog by remember { mutableStateOf(false) }
    var showHardwareDetails by remember { mutableStateOf(false) }

    if (showNameDialog) {
        TextEditDialog(
            title = stringResource(R.string.home_device_name_edit_title),
            hint = stringResource(R.string.home_device_name_edit_hint),
            initialValue = settingsManager.customDeviceName,
            onDismiss = { showNameDialog = false },
            onConfirm = {
                settingsManager.saveCustomDeviceName(it)
                showNameDialog = false
            }
        )
    }
    if (showHardwareDetails) {
        HardwareDetailsDialog(
            onDismiss = { showHardwareDetails = false },
            systemManager = systemManager,
            socManufacturer = socManufacturer,
            cpu = cpu,
            ram = ram,
            storage = storage
        )
    }

    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    /** Cùng chủ đề với [KaoriosToolboxTheme] (system/light/dark), không dùng [isSystemInDarkTheme]. */
    val appInDarkTheme = colorScheme.background.luminance() < 0.5f
    val appVersionLabel = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
        } catch (_: Throwable) {
            "—"
        }
    }
    val frameworkVersionLabel = remember {
        try {
            KaoriosFramework.getFrameworkVersion() ?: "—"
        } catch (_: Throwable) {
            "—"
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullH = maxHeight
        val wPx = with(density) { maxWidth.toPx() }
        // HyperOS: xanh dương → hồng → vàng nhạt (một chiều, stop phụ để blend mượt).
        val titleStops = if (appInDarkTheme) {
            listOf(
                Color(0xFF42A5F5),
                Color(0xFF9C7AFF),
                Color(0xFFFF7BAC),
                Color(0xFFFFCEA8),
                Color(0xFFFFF3D6)
            )
        } else {
            listOf(
                Color(0xFF1565C0),
                Color(0xFF7E57C2),
                Color(0xFFF06292),
                Color(0xFFFFE082),
                Color(0xFFFFECB8)
            )
        }
        val titleBrush = Brush.linearGradient(
            colors = titleStops,
            start = Offset(-wPx * 0.12f, -with(density) { 48.dp.toPx() }),
            end = Offset(wPx * 1.35f, with(density) { 168.dp.toPx() })
        )

        /* Chữ app trên nền GlassSurface (không double-gradient) */
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(top = fullH * 0.14f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = TextStyle(
                        brush = titleBrush,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.hyper_line_toolbox, appVersionLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.hyper_line_framework, frameworkVersionLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        /* Lớp 3: nội dung cuộn — Spacer đẩy thẻ xuống, kéo lên sẽ phủ lên khu chữ */
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .padding(bottom = 112.dp)
        ) {
            Spacer(modifier = Modifier.height(fullH * 0.40f))

            GlassCard(cornerRadius = 24.dp, elevation = 6.dp) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HyperDeviceRow(
                        label = stringResource(R.string.hw_device_name),
                        value = displayDeviceName.ifBlank { "—" },
                        showChevron = true,
                        onClick = { showNameDialog = true }
                    )
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    HyperDeviceRow(
                        label = stringResource(R.string.hw_storage),
                        value = stringResource(R.string.hw_storage_plain, storageFree, storageTotal),
                        showChevron = false,
                        onClick = {}
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            GlassCard(cornerRadius = 24.dp, elevation = 6.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.home_hardware_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_hardware_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    SoftwareRow(
                        Icons.Default.DeveloperBoard,
                        stringResource(R.string.hw_chip),
                        chip.ifBlank { "—" },
                        clipboardManager,
                        context
                    )
                    SoftwareRow(
                        Icons.Default.Speed,
                        stringResource(R.string.hw_cpu),
                        cpuValue,
                        clipboardManager,
                        context
                    )
                    SoftwareRow(
                        Icons.Default.Memory,
                        stringResource(R.string.hw_ram),
                        stringResource(R.string.hw_storage_plain, ramFree, ramTotal),
                        clipboardManager,
                        context
                    )
                    SoftwareRow(
                        Icons.Default.BatteryFull,
                        stringResource(R.string.hw_battery),
                        batteryValue,
                        clipboardManager,
                        context
                    )
                    SoftwareRow(
                        Icons.Default.Smartphone,
                        stringResource(R.string.hw_screen_resolution),
                        resolution,
                        clipboardManager,
                        context
                    )
                    Text(
                        text = stringResource(R.string.hyper_more_hardware),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { showHardwareDetails = true }
                            .padding(top = 8.dp, bottom = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            GlassCard(cornerRadius = 24.dp, elevation = 8.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.home_software_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_software_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    SoftwareInfoList(systemManager = systemManager)
                }
            }
        }
    }
}

@Composable
private fun HyperDeviceRow(
    label: String,
    value: String,
    showChevron: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            if (showChevron) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "›",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

