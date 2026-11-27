package com.kousei.kaorios.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AppShortcut
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.glass.GlassCard
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tools cho giao diện Floating / Gradient / Liquid Glass: lưới 2 cột Bento Card hiện đại,
 * khung icon có màu nhấn đặc trưng, chiều cao cân đối, typography rõ nét và hiệu ứng glass sang trọng.
 */
@Composable
internal fun ToolsGridScreen(
    systemManager: SystemManager,
    onNavigate: (String) -> Unit,
    keyboxStatus: KeyboxStatusState,
    onRefreshStatus: () -> Unit
) {
    var hasRoot by remember { mutableStateOf(false) }

    LaunchedEffect(systemManager) {
        hasRoot = withContext(Dispatchers.IO) { systemManager.checkRootAccess() }
    }

    data class Tool(
        val icon: ImageVector,
        val title: String,
        val desc: String,
        val route: String
    )

    val context = androidx.compose.ui.platform.LocalContext.current
    var ipcUnlocked by remember { mutableStateOf(com.kousei.kaorios.system.KsuManagerControl.isAweYukiIpcActiveCached()) }
    LaunchedEffect(Unit) {
        val active = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.kousei.kaorios.system.KsuManagerControl.isAweYukiIpcActive()
        }
        ipcUnlocked = active
    }
    val kernelManagerUnlocked = com.kousei.kaorios.system.KsuManagerControl.isSecretUnlocked(context) || ipcUnlocked
    val tools = listOf(
        Tool(
            icon = Icons.Default.Security,
            title = stringResource(R.string.integrity_fix),
            desc = stringResource(R.string.integrity_fix_desc),
            route = "integrity"
        ),
        Tool(
            icon = Icons.Default.Star,
            title = stringResource(R.string.features),
            desc = stringResource(R.string.features_desc),
            route = "features"
        ),
        Tool(
            icon = Icons.Default.AppShortcut,
            title = stringResource(R.string.spoofing_app),
            desc = stringResource(R.string.spoofing_app_desc),
            route = "spoofing"
        ),
        Tool(
            icon = Icons.Default.SaveAlt,
            title = stringResource(R.string.payload_dumper),
            desc = stringResource(R.string.payload_dumper_desc),
            route = "payload"
        ),
        Tool(
            icon = Icons.Default.VisibilityOff,
            title = stringResource(R.string.hide_features),
            desc = stringResource(R.string.hide_features_desc),
            route = "hides"
        ),
        Tool(
            icon = Icons.Default.Build,
            title = stringResource(R.string.diagnostics_title),
            desc = stringResource(R.string.diagnostics_desc),
            route = "diagnostics"
        )
    ) + if (kernelManagerUnlocked) {
        listOf(
            Tool(
                icon = Icons.Default.Memory,
                title = "Root Kernel Manager",
                desc = "Module, Superuser, Hide SELinux, Umount, ADB Root",
                route = "kernel_manager"
            )
        )
    } else {
        emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        KeyboxStatusSection(
            state = keyboxStatus,
            onRefresh = onRefreshStatus
        )
        Text(
            text = stringResource(R.string.system_tools),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )
        tools.forEach { tool ->
            ToolCard(
                icon = tool.icon,
                title = tool.title,
                desc = tool.desc,
                onClick = { onNavigate(tool.route) }
            )
        }
    }
}

@Composable
private fun ToolCard(
    icon: ImageVector,
    title: String,
    desc: String,
    onClick: () -> Unit
) {
    val haptic = rememberKaoriosHapticCallback()
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        elevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    haptic()
                    onClick()
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
