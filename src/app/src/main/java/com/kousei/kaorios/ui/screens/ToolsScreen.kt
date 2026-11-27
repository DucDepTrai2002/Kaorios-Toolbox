package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.ui.components.*
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.KaoriosTheme

private data class ToolItemSpec(
    val icon: ImageVector,
    val iconBackgroundColor: Color,
    val titleRes: Int,
    val descRes: Int,
    val route: String
)

@Composable
internal fun ToolsScreen(
    onNavigate: (String) -> Unit,
    keyboxStatus: KeyboxStatusState,
    onRefreshStatus: () -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()

    val context = androidx.compose.ui.platform.LocalContext.current
    var ipcUnlocked by remember { mutableStateOf(com.kousei.kaorios.system.KsuManagerControl.isAweYukiIpcActiveCached()) }
    LaunchedEffect(Unit) {
        val active = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.kousei.kaorios.system.KsuManagerControl.isAweYukiIpcActive()
        }
        ipcUnlocked = active
    }
    val secretUnlocked = com.kousei.kaorios.system.KsuManagerControl.isSecretUnlocked(context) || ipcUnlocked
    val toolItems = remember(secretUnlocked) {
        listOf(
            ToolItemSpec(
                icon = Icons.Default.Security,
                iconBackgroundColor = Color(0xFF0FA958),
                titleRes = R.string.integrity_fix,
                descRes = R.string.integrity_fix_desc,
                route = "integrity"
            ),
            ToolItemSpec(
                icon = Icons.Default.Star,
                iconBackgroundColor = Color(0xFFE69A27),
                titleRes = R.string.features,
                descRes = R.string.features_desc,
                route = "features"
            ),
            ToolItemSpec(
                icon = Icons.Default.PhoneAndroid,
                iconBackgroundColor = Color(0xFF1E88E5),
                titleRes = R.string.spoofing_app,
                descRes = R.string.spoofing_app_desc,
                route = "spoofing"
            ),
            ToolItemSpec(
                icon = Icons.Default.Download,
                iconBackgroundColor = Color(0xFF00ACC1),
                titleRes = R.string.payload_dumper,
                descRes = R.string.payload_dumper_desc,
                route = "payload"
            ),
            ToolItemSpec(
                icon = Icons.Default.VisibilityOff,
                iconBackgroundColor = Color(0xFF7E57C2),
                titleRes = R.string.hide_features,
                descRes = R.string.hide_features_desc,
                route = "hides"
            ),
            ToolItemSpec(
                icon = Icons.Default.Build,
                iconBackgroundColor = Color(0xFF607D8B),
                titleRes = R.string.diagnostics_title,
                descRes = R.string.diagnostics_desc,
                route = "diagnostics"
            )
        ) + if (secretUnlocked) {
            listOf(
                ToolItemSpec(
                    icon = Icons.Default.Memory,
                    iconBackgroundColor = Color(0xFF4527A0),
                    titleRes = R.string.module_control_title,
                    descRes = R.string.module_control_desc,
                    route = "kernel_manager"
                )
            )
        } else {
            emptyList()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "keybox_card") {
            KeyboxStatusSection(
                state = keyboxStatus,
                onRefresh = onRefreshStatus
            )
        }

        item(key = "system_tools_section") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.system_tools),
                    style = KaoriosTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = KaoriosTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )

                KaoriosCard(cornerRadius = 24.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        toolItems.forEachIndexed { index, item ->
                            ModernToolRow(
                                item = item,
                                onClick = {
                                    haptic()
                                    onNavigate(item.route)
                                }
                            )
                            if (index < toolItems.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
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
internal fun KeyboxStatusSection(
    state: KeyboxStatusState,
    onRefresh: () -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(KaoriosTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VpnKey,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = KaoriosTheme.colorScheme.primary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.keybox_status_title),
                        style = KaoriosTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = KaoriosTheme.colorScheme.onSurface
                    )
                    KeyboxStatusBadge(state = state)
                }
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(KaoriosTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
                    .clickable {
                        haptic()
                        onRefresh()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.sync),
                    modifier = Modifier.size(20.dp),
                    tint = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state is KeyboxStatusState.Ready && state.value.totalValid != null) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = KaoriosTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${state.value.totalValid}",
                        style = KaoriosTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = KaoriosTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.keybox_status_valid_count, state.value.totalValid)
                            .replace("${state.value.totalValid}", "")
                            .trim()
                            .ifEmpty { "Keys" },
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }

                state.value.lastUpdated?.let { updated ->
                    Text(
                        text = stringResource(R.string.keybox_status_updated, updated),
                        style = KaoriosTheme.typography.labelSmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f).padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyboxStatusBadge(state: KeyboxStatusState) {
    // Signature: một chấm trạng thái nhỏ mang màu ngữ nghĩa, nhãn đọc như chữ thường.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (state) {
            KeyboxStatusState.Loading -> {
                KaoriosProgressIndicator(
                    modifier = Modifier.size(8.dp),
                    strokeWidth = 2.dp,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.downloading_data),
                    style = KaoriosTheme.typography.labelSmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
            KeyboxStatusState.Error -> {
                StatusDot(KaoriosTheme.colorScheme.error)
                Text(
                    text = stringResource(R.string.keybox_status_error),
                    style = KaoriosTheme.typography.labelSmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            is KeyboxStatusState.Ready -> {
                StatusDot(StatusOk)
                Text(
                    text = state.value.status.replaceFirstChar { it.uppercase() },
                    style = KaoriosTheme.typography.labelSmall,
                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Xanh ngữ nghĩa, hạ độ bão hoà để nằm trong thang trung tính. */
private val StatusOk = Color(0xFF34C759)

@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun ModernToolRow(
    item: ToolItemSpec,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (interactionSource == null) Modifier.clickable(onClick = onClick)
                else Modifier.clickable(interactionSource = interactionSource, indication = null, onClick = onClick))
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(item.iconBackgroundColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = Color.White
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = stringResource(item.titleRes),
                style = KaoriosTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = KaoriosTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(item.descRes),
                style = KaoriosTheme.typography.bodySmall,
                color = KaoriosTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = KaoriosTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
    }
}
