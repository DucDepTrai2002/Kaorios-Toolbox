package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Settings
import com.kousei.kaorios.ui.components.KaoriosButton
import com.kousei.kaorios.ui.components.KaoriosDialog
import com.kousei.kaorios.ui.components.KaoriosSwitch
import com.kousei.kaorios.ui.components.KaoriosTextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kousei.kaorios.R
import com.kousei.kaorios.payload.model.ArchiveInfo
import com.kousei.kaorios.payload.model.PartitionInfo
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.PayloadDumpIntents
import com.kousei.kaorios.payload.PayloadOutputPaths
import com.kousei.kaorios.payload.utils.DumpUtil
import com.kousei.kaorios.payload.utils.MiscUtil.getItemShape
import com.kousei.kaorios.payload.utils.MiscUtil.getRealPathFromUri
import com.kousei.kaorios.payload.utils.MiscUtil.isManageExternalStoragePermissionGranted
import com.kousei.kaorios.payload.utils.MiscUtil.sizeIn
import com.kousei.kaorios.payload.utils.ParseUtil
import com.kousei.kaorios.payload.utils.PreferencesUtil
import com.kousei.kaorios.payload.utils.UserAgentUtil
import com.kousei.kaorios.payload.viewmodel.PayloadDumperViewModel
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import java.io.File

private fun openPayloadProjectInBrowser(context: Context) {
    val app = context.applicationContext
    val url = "https://github.com/rcmiku/Payload-Dumper-Compose"
    try {
        app.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        )
    } catch (_: Exception) {
        Toast.makeText(
            app,
            app.getString(R.string.payload_open_browser_failed),
            Toast.LENGTH_LONG
        ).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayloadDumperScreen(
    viewModel: PayloadDumperViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberKaoriosHapticCallback()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val pathOrUrl = rememberSaveable {
        mutableStateOf(PreferencesUtil(context).perfGet("pathOrUrl") ?: "")
    }
    val partitionInfoList by viewModel.cachePartitionInfoList.collectAsState()
    val archiveInfo by viewModel.archiveInfo.collectAsState()
    val payload by viewModel.payload.collectAsState()
    val searchValue by viewModel.search.collectAsState()
    val dumpedImagePaths by viewModel.dumpedImagePaths.collectAsState()
    val selectedForBatchDump by viewModel.selectedForBatchDump.collectAsState()
    val pathOrUrlClearGen by viewModel.pathOrUrlClearGeneration.collectAsState()

    LaunchedEffect(pathOrUrlClearGen) {
        if (pathOrUrlClearGen > 0L) {
            pathOrUrl.value = ""
            keyboard?.hide()
            focusManager.clearFocus()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                pathOrUrl.value = PreferencesUtil(context).perfGet("pathOrUrl") ?: ""
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var settingsMenuExpanded by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showUaDialog by remember { mutableStateOf(false) }
    var showPermDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var detailPartition by remember { mutableStateOf<PartitionInfo?>(null) }
    val zipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            getRealPathFromUri(context, it)?.let { path ->
                pathOrUrl.value = path
                PreferencesUtil(context).perfSet("pathOrUrl", path)
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            getRealPathFromUri(context, it)?.let { path ->
                PreferencesUtil(context).perfSet("customFolder", path)
                Toast.makeText(
                    context,
                    context.getString(R.string.payload_folder_saved),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val manageFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val msg = if (isManageExternalStoragePermissionGranted()) {
            R.string.payload_permission_granted
        } else {
            R.string.payload_permission_not_granted
        }
        Toast.makeText(context, context.getString(msg), Toast.LENGTH_SHORT).show()
    }

    KaoriosScaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            KaoriosTopBar(
                title = stringResource(R.string.payload_dumper),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (selectedForBatchDump.isNotEmpty()) {
                            KaoriosIconButton(
                                onClick = {
                                    haptic()
                                    val p = payload ?: return@KaoriosIconButton
                                    scope.launch {
                                        viewModel.registerPayloadJob(coroutineContext[Job]!!)
                                        val names = selectedForBatchDump.toList()
                                        val parts = viewModel.partitionInfoList.value
                                        val idleNames = names.filter { n ->
                                            parts.find { it.partitionName == n }?.isDownloading == false
                                        }
                                        if (idleNames.isEmpty()) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.payload_batch_nothing_to_dump),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@launch
                                        }
                                        for (name in idleNames) {
                                            val info =
                                                viewModel.partitionInfoList.value.find { it.partitionName == name }
                                                    ?: continue
                                            if (info.isDownloading) continue
                                            runPartitionDump(context, viewModel, info, p)
                                        }
                                        viewModel.clearBatchDumpSelection()
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = stringResource(R.string.payload_cd_batch_dump),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        KaoriosIconButton(
                            onClick = {
                                haptic()
                                viewModel.clearFullSession()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.payload_clear_session_cd),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        KaoriosIconButton(
                            onClick = {
                                haptic()
                                if (isManageExternalStoragePermissionGranted()) {
                                    folderLauncher.launch(null)
                                } else {
                                    showPermDialog = true
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = stringResource(R.string.payload_pick_folder_cd),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box {
                            KaoriosIconButton(
                                onClick = {
                                    haptic()
                                    settingsMenuExpanded = true
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = stringResource(R.string.payload_tools_settings),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            KaoriosActionMenu(
                                expanded = settingsMenuExpanded,
                                labels = listOf(
                                    stringResource(R.string.payload_menu_custom_ua),
                                    stringResource(R.string.payload_menu_custom_folder),
                                    stringResource(R.string.payload_menu_about)
                                ),
                                onDismissRequest = { settingsMenuExpanded = false },
                                onSelect = { index ->
                                    haptic()
                                    settingsMenuExpanded = false
                                    when (index) {
                                        0 -> showUaDialog = true
                                        1 -> if (isManageExternalStoragePermissionGranted()) {
                                            folderLauncher.launch(null)
                                        } else {
                                            showPermDialog = true
                                        }
                                        2 -> showAboutDialog = true
                                    }
                                }
                            )
                        }
                    }
                },
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 112.dp)
        ) {
            item {
                KaoriosCard {
                    KaoriosTextField(
                        value = searchValue,
                        onValueChange = { viewModel.updateSearch(it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.payload_search)) },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchValue.isNotEmpty()) {
                                KaoriosIconButton(onClick = {
                                    haptic()
                                    viewModel.updateSearch("")
                                }) {
                                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.payload_clear))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent,
                        ),
                    )
                }
            }

            item {
                AnimatedVisibility(
                    visible = searchValue.isEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    KaoriosCard {
                        Column(modifier = Modifier.padding(4.dp)) {
                            KaoriosListItem(
                                headlineContent = { Text(stringResource(R.string.payload_from_local)) },
                                leadingContent = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_payload_local),
                                        contentDescription = stringResource(R.string.payload_cd_local),
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(28.dp)
                                    )
                                },
                                modifier = Modifier.clickable {
                                    haptic()
                                    if (isManageExternalStoragePermissionGranted()) {
                                        zipLauncher.launch("application/zip")
                                    } else {
                                        showPermDialog = true
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                            KaoriosDivider(color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            KaoriosListItem(
                                headlineContent = { Text(stringResource(R.string.payload_from_url)) },
                                leadingContent = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_payload_url),
                                        contentDescription = stringResource(R.string.payload_cd_url),
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(28.dp)
                                    )
                                },
                                modifier = Modifier.clickable {
                                    haptic()
                                    showUrlDialog = true
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                            KaoriosDivider(color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            KaoriosListItem(
                                headlineContent = { Text("Dump từ máy (Root)") },
                                supportingContent = { Text("Trích xuất phân vùng chính (boot, init_boot, vendor_boot, vbmeta) của ROM đang chạy") },
                                leadingContent = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_payload_local),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(28.dp)
                                    )
                                },
                                modifier = Modifier.clickable {
                                    haptic()
                                    Toast.makeText(context, "Đang dump phân vùng từ máy (Root)...", Toast.LENGTH_SHORT).show()
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        val outDir = "/sdcard/Download/Kaorios_Dump"
                                        val cmd = """
                                            slot=${'$'}(getprop ro.boot.slot_suffix)
                                            mkdir -p "$outDir" || exit 1
                                            count=0
                                            for p in boot init_boot vendor_boot dtbo vbmeta recovery; do
                                                blk="/dev/block/by-name/${'$'}{p}${'$'}{slot}"
                                                [ -e "${'$'}blk" ] || blk="/dev/block/by-name/${'$'}{p}"
                                                if [ -e "${'$'}blk" ]; then
                                                    dd if="${'$'}blk" of="$outDir/${'$'}{p}.img" bs=4M 2>/dev/null && count=${'$'}((count + 1))
                                                fi
                                            done
                                            [ "${'$'}count" -gt 0 ]
                                        """.trimIndent()
                                        val ok = runCatching {
                                            val proc = ProcessBuilder("su", "-c", cmd).start()
                                            proc.waitFor() == 0
                                        }.getOrDefault(false)
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                            val msg = if (ok) "Đã dump phân vùng vào $outDir" else "Dump thất bại (kiểm tra quyền Root)"
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }
            }

            item {
                KaoriosButton(
                    onClick = {
                        haptic()
                        scope.launch {
                            viewModel.registerPayloadJob(coroutineContext[Job]!!)
                            ParseUtil().parseSession(pathOrUrl.value) { session ->
                                viewModel.setSession(session)
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.payload_parse))
                }
            }

            item {
                archiveInfo?.let { PayloadRomInfoCard(it) }
            }

            if (partitionInfoList.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.payload_image_list),
                        style = KaoriosTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = KaoriosTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            itemsIndexed(partitionInfoList) { index, partitionInfo ->
                val shape = getItemShape(
                    prevItem = partitionInfoList.getOrNull(index - 1),
                    nextItem = partitionInfoList.getOrNull(index + 1),
                    corner = 16.dp,
                    subCorner = 4.dp
                )
                KaoriosShapedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable {
                            haptic()
                            detailPartition = partitionInfo
                        },
                    shape = shape,
                ) {
                    PayloadPartitionRow(
                        partitionInfo = partitionInfo,
                        dumpedImagePath = dumpedImagePaths[partitionInfo.partitionName],
                        batchDumpSelected = partitionInfo.partitionName in selectedForBatchDump,
                        onBatchDumpSelectedChange = { checked ->
                            haptic()
                            viewModel.setBatchDumpSelected(partitionInfo.partitionName, checked)
                        },
                        onDump = {
                            haptic()
                            val p = payload ?: return@PayloadPartitionRow
                            scope.launch {
                                viewModel.registerPayloadJob(coroutineContext[Job]!!)
                                runPartitionDump(context, viewModel, partitionInfo, p)
                            }
                        },
                        onOpenDumpFolder = { path ->
                            haptic()
                            val file = File(path)
                            if (!PayloadDumpIntents.openContainingFolder(context, file)) {
                                PayloadDumpIntents.showOpenFailedToast(context)
                            }
                        },
                        onShareDump = { path ->
                            haptic()
                            val file = File(path)
                            if (!PayloadDumpIntents.shareDumpedFile(context, file)) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.payload_share_failed),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(64.dp)) }
        }
    }

    if (showUrlDialog) {
        PayloadUrlInputDialog(
            onDismiss = { showUrlDialog = false },
            onConfirm = { url ->
                pathOrUrl.value = url
                PreferencesUtil(context).perfSet("pathOrUrl", url)
                showUrlDialog = false
            }
        )
    }

    if (showUaDialog) {
        PayloadCustomUserAgentDialog(onDismiss = { showUaDialog = false })
    }

    if (showPermDialog) {
        PayloadStoragePermissionDialog(
            onDismiss = { showPermDialog = false },
            onOpenSettings = {
                val uri = Uri.parse("package:${context.packageName}")
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    uri
                )
                manageFilesLauncher.launch(intent)
                showPermDialog = false
            }
        )
    }

    if (showAboutDialog) {
        PayloadAboutDialog(onDismiss = { showAboutDialog = false })
    }

    detailPartition?.let { p ->
        KaoriosDialog(
            onDismissRequest = { detailPartition = null },
            title = { Text(stringResource(R.string.payload_image_info)) },
            text = {
                Column {
                    PayloadInfoRow(stringResource(R.string.payload_image_name), p.partitionName)
                    PayloadInfoRow(stringResource(R.string.payload_image_size), p.size.sizeIn())
                    PayloadInfoRow(stringResource(R.string.payload_raw_size), p.rawSize.sizeIn())
                    PayloadInfoRow(stringResource(R.string.payload_image_sha256), p.sha256)
                }
            },
            confirmButton = {
                KaoriosTextButton(text = stringResource(R.string.close), onClick = {
                    haptic()
                    detailPartition = null
                })
            }
        )
    }
}

@Composable
private fun PayloadInfoRow(title: String, value: String) {
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(title, style = KaoriosTheme.typography.labelMedium, color = KaoriosTheme.colorScheme.primary)
        Text(
            value,
            style = KaoriosTheme.typography.bodyMedium,
            color = KaoriosTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun PayloadRomInfoCard(archiveInfo: ArchiveInfo) {
    KaoriosCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.payload_ota_info),
                style = KaoriosTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = KaoriosTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            PayloadInfoRow(stringResource(R.string.payload_file_size), archiveInfo.fileSize.sizeIn())
            PayloadInfoRow(
                stringResource(R.string.payload_security_patch),
                archiveInfo.securityPatchLevel.ifEmpty { "—" }
            )
            PayloadInfoRow(stringResource(R.string.payload_file_name), archiveInfo.fileName)
        }
    }
}

private suspend fun runPartitionDump(
    context: Context,
    viewModel: PayloadDumperViewModel,
    partitionInfo: PartitionInfo,
    payload: Payload,
) {
    viewModel.updateDownloadState(partitionInfo.partitionName, true)
    var success = true
    try {
        val activeSource = viewModel.getActiveSession()?.source
        if (activeSource == null) {
            viewModel.updateDownloadState(partitionInfo.partitionName, false)
            Toast.makeText(context, "Payload session is no longer active. Parse the OTA again.", Toast.LENGTH_SHORT).show()
            return
        }
        DumpUtil().dump(
            partitionName = partitionInfo.partitionName,
            payload = payload,
            onProgressUpdate = { bytes ->
                viewModel.updateProgress(
                    partitionName = partitionInfo.partitionName,
                    progress = (bytes / partitionInfo.size.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                )
            },
            onFailure = {
                success = false
                viewModel.updateDownloadState(partitionInfo.partitionName, false)
            },
            source = activeSource
        )
    } catch (_: CancellationException) {
        viewModel.updateDownloadState(partitionInfo.partitionName, false)
        viewModel.updateProgress(partitionInfo.partitionName, 0f)
        return
    }
    if (success) {
        viewModel.updateProgress(partitionInfo.partitionName, 1f)
        val img = PayloadOutputPaths.imageFile(context, payload, partitionInfo.partitionName)
        if (img.exists()) {
            viewModel.setDumpedImagePath(partitionInfo.partitionName, img.absolutePath)
        }
    }
}

@Composable
private fun PayloadPartitionRow(
    partitionInfo: PartitionInfo,
    dumpedImagePath: String?,
    batchDumpSelected: Boolean,
    onBatchDumpSelectedChange: (Boolean) -> Unit,
    onDump: () -> Unit,
    onOpenDumpFolder: (String) -> Unit,
    onShareDump: (String) -> Unit
) {
    val batchSelectCd = stringResource(R.string.payload_cd_select_for_dump)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_payload_partition),
            contentDescription = stringResource(R.string.payload_cd_partition),
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                partitionInfo.partitionName,
                style = KaoriosTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                partitionInfo.size.sizeIn(),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }
        when {
            partitionInfo.isDownloading && partitionInfo.progress < 1f -> {
                KaoriosProgressIndicator(
                    progress = { partitionInfo.progress },
                    modifier = Modifier.size(48.dp),
                    strokeWidth = 3.dp
                )
            }
            !partitionInfo.isDownloading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    KaoriosButton(
                        onClick = onDump,
                        modifier = Modifier
                            .width(72.dp)
                            .heightIn(min = 48.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KaoriosTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Text(
                            stringResource(R.string.payload_dump),
                            style = KaoriosTheme.typography.labelMedium,
                            color = KaoriosTheme.colorScheme.primary
                        )
                    }
                    KaoriosCheckbox(
                        checked = batchDumpSelected,
                        onCheckedChange = onBatchDumpSelectedChange,
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = batchSelectCd },
                        colors = CheckboxDefaults.colors(
                            checkedColor = KaoriosTheme.colorScheme.primary,
                            uncheckedColor = KaoriosTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!dumpedImagePath.isNullOrBlank()) {
                        KaoriosIconButton(
                            onClick = { onOpenDumpFolder(dumpedImagePath) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = stringResource(R.string.payload_cd_open_dump_folder),
                                modifier = Modifier.size(20.dp),
                                tint = KaoriosTheme.colorScheme.primary
                            )
                        }
                        KaoriosIconButton(
                            onClick = { onShareDump(dumpedImagePath) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = stringResource(R.string.payload_cd_share_dump),
                                modifier = Modifier.size(20.dp),
                                tint = KaoriosTheme.colorScheme.primary
                            )
                        }
                    }
                    KaoriosSurface(
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = KaoriosTheme.colorScheme.secondaryContainer
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stringResource(R.string.payload_done),
                                style = KaoriosTheme.typography.labelMedium,
                                color = KaoriosTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PayloadUrlInputDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payload_ota_url)) },
        text = {
            KaoriosTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    if (text.isNotEmpty()) {
                        KaoriosIconButton(onClick = {
                            haptic()
                            text = ""
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.payload_clear))
                        }
                    }
                }
            )
        },
        dismissButton = {
            KaoriosTextButton(text = stringResource(R.string.cancel), onClick = {
                haptic()
                onDismiss()
            })
        },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.payload_confirm),
                onClick = {
                    haptic()
                    if (text.isNotBlank()) onConfirm(text.trim())
                },
                enabled = text.isNotBlank()
            )
        }
    )
}

@Composable
private fun PayloadCustomUserAgentDialog(onDismiss: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    val context = LocalContext.current
    val prefs = remember { PreferencesUtil(context) }
    var enabled by rememberSaveable {
        mutableStateOf(prefs.perfGetBoolean("isCustomUserAgentEnabled"))
    }
    var ua by rememberSaveable {
        mutableStateOf(prefs.perfGet("customUserAgent") ?: UserAgentUtil.DEFAULT_USER_AGENT)
    }
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payload_custom_ua_setting)) },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.payload_custom_ua), modifier = Modifier.weight(1f))
                    KaoriosSwitch(
                        label = stringResource(R.string.payload_custom_ua),
                    checked = enabled,
                        onCheckedChange = {
                            haptic()
                            enabled = it
                            prefs.perfSet("isCustomUserAgentEnabled", it)
                        }
                    )
                }
                AnimatedVisibility(visible = enabled) {
                    KaoriosTextField(
                        value = ua,
                        onValueChange = { ua = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        minLines = 2,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.payload_confirm),
                onClick = {
                    haptic()
                    val finalUa = ua.ifBlank {
                        UserAgentUtil.DEFAULT_USER_AGENT.also { ua = it }
                    }
                    prefs.perfSet("customUserAgent", finalUa)
                    onDismiss()
                }
            )
        },
        dismissButton = {
            KaoriosTextButton(text = stringResource(R.string.cancel), onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}

@Composable
private fun PayloadStoragePermissionDialog(onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payload_storage_permission_title)) },
        text = { Text(stringResource(R.string.payload_permission_summary)) },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.payload_confirm), onClick = {
                haptic()
                onOpenSettings()
            })
        },
        dismissButton = {
            KaoriosTextButton(text = stringResource(R.string.cancel), onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}

@Composable
private fun PayloadAboutDialog(onDismiss: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    val context = LocalContext.current
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payload_about_title)) },
        text = {
            Column {
                Text(
                    "${stringResource(R.string.payload_developer)}: ${stringResource(R.string.payload_author_rcmiku)}",
                    style = KaoriosTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.payload_app_info_desc),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            KaoriosTextButton(text = stringResource(R.string.payload_open_github),
                onClick = {
                    haptic()
                    openPayloadProjectInBrowser(context)
                }
            )
        },
        dismissButton = {
            KaoriosTextButton(text = stringResource(R.string.close), onClick = {
                haptic()
                onDismiss()
            })
        }
    )
}
