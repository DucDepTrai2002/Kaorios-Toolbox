package com.kousei.kaorios.ui.screens

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager

@Composable
fun HomeScreen(systemManager: SystemManager, settingsManager: SettingsManager) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { DeviceMainCard(systemManager, settingsManager) }
        item { DeviceDetailCard(systemManager) }
        item { Spacer(modifier = Modifier.height(64.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceMainCard(systemManager: SystemManager, settingsManager: SettingsManager) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val marketName = systemManager.getDeviceInfo("marketname")
    val androidVer = systemManager.getDeviceInfo("android_ver")
    val sdkInt = systemManager.getDeviceInfo("sdk_int")
    val securityPatch = systemManager.getDeviceInfo("security_patch")
    
    val avatarFile = settingsManager.getAvatarFile()
    val avatarTrigger = settingsManager.avatarUpdateTrigger

    KaoriosShapedCard(shape = CardDefaults.shape) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (avatarFile.exists() && avatarTrigger >= 0) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(avatarFile)
                        .setParameter("time", avatarTrigger)
                        .memoryCacheKey(avatarTrigger.toString())
                        .diskCacheKey(avatarTrigger.toString())
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            } else {
                val brandStr = systemManager.getDeviceInfo("brand").lowercase().replace(Regex("[^a-z0-9]"), "")
                val resId = context.resources.getIdentifier("brand_$brandStr", "drawable", context.packageName)
                val fallbackResId = context.resources.getIdentifier("kaorios_logo", "drawable", context.packageName)
                val finalResId = if (resId != 0) resId else fallbackResId
                
                if (finalResId != 0) {
                    Icon(
                        painter = painterResource(id = finalResId),
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column {
                Text(
                    text = marketName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = {
                            clipboardManager.setText(AnnotatedString(marketName))
                            Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        }
                    )
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = {
                            val textToCopy = context.getString(R.string.android_version, androidVer, sdkInt)
                            clipboardManager.setText(AnnotatedString(textToCopy))
                            Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        }
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            R.string.android_version,
                            androidVer,
                            sdkInt
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = {
                            clipboardManager.setText(AnnotatedString(securityPatch))
                            Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        }
                    )
                ) {
                    var isUnlocked by remember { mutableStateOf(false) }
                    
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            isUnlocked = com.kousei.kaorios.system.AttestationHelper.isBootloaderUnlocked()
                        }
                    }
                    
                    Icon(
                        imageVector = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (isUnlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.security_patch, securityPatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceDetailCard(systemManager: SystemManager) {
    var showSerial by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val serial = systemManager.getDeviceInfo("serial")

    KaoriosCard {
        Column(modifier = Modifier.padding(16.dp)) {
            InfoRow(Icons.AutoMirrored.Filled.Label, stringResource(R.string.brand), systemManager.getDeviceInfo("brand"))
            InfoRow(Icons.Default.Factory, stringResource(R.string.manufacturer), systemManager.getDeviceInfo("manufacturer"))
            InfoRow(Icons.Default.Inventory, stringResource(R.string.product), systemManager.getDeviceInfo("product"))
            InfoRow(Icons.Default.Code, stringResource(R.string.codename), systemManager.getDeviceInfo("device"))
            InfoRow(Icons.Default.Devices, stringResource(R.string.device_model), systemManager.getDeviceInfo("model"))

            ListItem(
                modifier = Modifier
                    .combinedClickable(
                        onClick = { showSerial = !showSerial },
                        onLongClick = {
                            clipboardManager.setText(AnnotatedString(serial))
                            Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                        }
                    ),
                headlineContent = { Text(stringResource(R.string.serial), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) },
                supportingContent = {
                    Text(if (showSerial) serial else stringResource(R.string.tap_to_show),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                },
                leadingContent = {
                    Icon(Icons.Default.Numbers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )

            InfoRow(Icons.Default.Terminal, stringResource(R.string.kernel), systemManager.getDeviceInfo("kernel"))
            InfoRow(Icons.Default.Fingerprint, stringResource(R.string.fingerprint), systemManager.getDeviceInfo("fingerprint"))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InfoRow(icon: ImageVector, label: String, value: String) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    ListItem(
        modifier = Modifier
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    clipboardManager.setText(AnnotatedString(value))
                    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                }
            ),
        headlineContent = { Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) },
        supportingContent = { Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) },
        leadingContent = {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}
