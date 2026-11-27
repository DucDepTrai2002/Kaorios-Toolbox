package com.kousei.kaorios.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import android.media.ExifInterface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WbSunny
import com.kousei.kaorios.ui.liquid.KaoriosDialog
import com.kousei.kaorios.ui.liquid.KaoriosTextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.ui.glass.GlassCard
import com.kousei.kaorios.ui.glass.softwareHeaderGradientBrush
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kousei.kaorios.ui.theme.isGlassStyle
import com.kousei.kaorios.util.BatteryInfo
import com.kousei.kaorios.util.CpuInfo
import com.kousei.kaorios.util.HardwareInfo
import com.kousei.kaorios.util.RamInfo
import com.kousei.kaorios.util.StorageInfo
import com.kousei.kaorios.util.WeatherInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
/**
 * HomeScreen kiểu OxygenOS "About phone":
 *  - Hero card lớn: avatar import được, tên thiết bị sửa được, ảnh nền import được.
 *  - Grid 2 cột các chỉ số phần cứng (ép kích thước bằng nhau), nhấn để mở rộng inline.
 *  - Card "Giới thiệu thiết bị" lớn — gradient band chỉ hiển thị ở chế độ Gradient.
 */
@Composable
fun HomeFloatingScreen(systemManager: SystemManager, settingsManager: SettingsManager) {
    if (isGlassStyle(settingsManager.uiStyle) &&
        settingsManager.homeAboutLayout == SettingsManager.VALUE_HOME_ABOUT_HYPER_OS
    ) {
        HomeHyperAboutScreen(systemManager = systemManager, settingsManager = settingsManager)
        return
    }

    val context = LocalContext.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    val cachedHw = HomeSessionCache.hardware
    var ram by remember { mutableStateOf(cachedHw?.ram ?: RamInfo(0, 0)) }
    var storage by remember { mutableStateOf(cachedHw?.storage ?: StorageInfo(0, 0)) }
    var battery by remember { mutableStateOf(cachedHw?.battery ?: BatteryInfo(0, false, 0, 0)) }
    var cpu by remember { mutableStateOf(cachedHw?.cpu ?: CpuInfo(0, 0)) }
    var socManufacturer by remember { mutableStateOf(cachedHw?.socManufacturer ?: "—") }
    var weather by remember { mutableStateOf(HomeSessionCache.weather) }

    val area = "" // Không có reverse-geocode: không hiển thị dòng địa danh; wttr chỉ hiện khi API trả tên thật

    val weatherPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        scope.launch {
            val (lat, lon) = resolveBestLastKnownLocation(context, granted)
            HomeSessionCache.ensureWeatherAsync(lat, lon, area, force = true)
            weather = HomeSessionCache.weather
        }
    }

    LaunchedEffect(Unit) {
        HomeSessionCache.ensureHardwareAsync(context)
        HomeSessionCache.hardware?.let {
            ram = it.ram
            storage = it.storage
            battery = it.battery
            cpu = it.cpu
            socManufacturer = it.socManufacturer
        }

        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!coarseGranted) {
            weatherPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            return@LaunchedEffect
        }

        val (lat, lon) = resolveBestLastKnownLocation(context, true)
        HomeSessionCache.ensureWeatherAsync(lat, lon, area)
        weather = HomeSessionCache.weather
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroCard(
            context = context,
            settingsManager = settingsManager,
            systemManager = systemManager
        )
        HardwareGrid(
            ram = ram,
            storage = storage,
            battery = battery,
            weather = weather,
            cpu = cpu,
            systemManager = systemManager,
            socManufacturer = socManufacturer
        )
        SoftwareInfoCard(systemManager = systemManager)
    }
}

@Composable
private fun HeroCard(
    context: Context,
    settingsManager: SettingsManager,
    systemManager: SystemManager
) {
    val avatarFile = settingsManager.getAvatarFile()
    val avatarTrigger = settingsManager.avatarUpdateTrigger
    val heroFile = settingsManager.getHeroImageFile()
    val heroVideoFile = settingsManager.getHeroVideoFile()
    val heroTrigger = settingsManager.heroImageUpdateTrigger
    val heroVideoTrigger = settingsManager.heroVideoUpdateTrigger

    // Tạo derived state để theo dõi sự tồn tại của video file
    // Dùng remember với heroVideoTrigger làm key để recalculate khi trigger thay đổi
    // (khi user chọn video mới, trigger được update → heroVideoExists recalculate)
    val heroVideoExists by remember(heroVideoTrigger) { derivedStateOf { heroVideoFile.exists() } }

    val deviceNameDefault = systemManager.getDeviceInfo("marketname")
    val displayDeviceName = settingsManager.customDeviceName.ifBlank { deviceNameDefault }

    var showAvatarDialog by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showHeroDialog by remember { mutableStateOf(false) }

    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }
    // Track when player is ready to force recomposition and avoid black screen
    var isPlayerReady by remember { mutableStateOf(false) }

    // Theo dõi trigger bằng snapshotFlow để restart player ngay khi trigger thay đổi
    LaunchedEffect(heroVideoTrigger) {
        snapshotFlow { heroVideoTrigger }
            .collect { trigger ->
                // Reset player khi trigger thay đổi
                isPlayerReady = false
                exoPlayer?.release()
                exoPlayer = null

                if (heroVideoFile.exists() && trigger > 0) {
                    val player = ExoPlayer.Builder(context).build().apply {
                        repeatMode = Player.REPEAT_MODE_ALL
                        volume = 0f
                        setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(heroVideoFile)))
                        // Sử dụng listener để set isPlayerReady khi video thực sự ready
                        // thay vì set ngay sau prepare() vì prepare() là async
                        addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (playbackState == Player.STATE_READY) {
                                    isPlayerReady = true
                                }
                            }
                        })
                        prepare()
                        playWhenReady = true
                    }
                    exoPlayer = player
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            exoPlayer?.release()
        }
    }

    if (showAvatarDialog) {
        AvatarDialog(
            context = context,
            settingsManager = settingsManager,
            onDismiss = { showAvatarDialog = false },
            onAvatarUpdated = { settingsManager.notifyAvatarUpdated() }
        )
    }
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
    if (showSubtitleDialog) {
        TextEditDialog(
            title = stringResource(R.string.home_hero_subtitle_edit_title),
            hint = stringResource(R.string.home_hero_subtitle_edit_hint),
            initialValue = settingsManager.customHeroSubtitle,
            onDismiss = { showSubtitleDialog = false },
            onConfirm = {
                settingsManager.saveCustomHeroSubtitle(it)
                showSubtitleDialog = false
            }
        )
    }
    if (showHeroDialog) {
        HeroImageDialog(
            settingsManager = settingsManager,
            onDismiss = { showHeroDialog = false },
            onVideoTriggerUpdate = { settingsManager.notifyHeroVideoUpdated() }
        )
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f),
        cornerRadius = 28.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                .clickable { showHeroDialog = true }
        ) {
            // Nền: video nếu có (sau khi player sẵn sàng), fallback về image/custom image, cuối cùng drawable/home_hero
            // Nếu video đang load nhưng chưa ready, hiển thị ảnh placeholder (default hoặc custom hero image)
            val showVideo = heroVideoExists && heroVideoTrigger > 0
            val showVideoPlayer = showVideo && isPlayerReady
            val showPlaceholderImage = showVideo && !isPlayerReady

            if (showPlaceholderImage) {
                // Hiển thị ảnh placeholder trong khi video đang load
                if (heroFile.exists()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(heroFile)
                            .scale(coil.size.Scale.FILL)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.home_hero),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            } else if (showVideoPlayer) {
                exoPlayer?.let { player ->
                    AndroidView(
                        factory = { ctx ->
                            androidx.media3.ui.PlayerView(ctx).apply {
                                this.player = player
                                useController = false
                                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else if (heroFile.exists() && heroTrigger >= 0) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(heroFile)
                        .scale(coil.size.Scale.FILL)
                        .memoryCacheKey("hero-$heroTrigger")
                        .diskCacheKey("hero-$heroTrigger")
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.home_hero),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            // Scrim: tối dần về đáy trái để chữ trắng đọc được trên vùng trời sáng của ảnh.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.10f),
                            0.45f to Color.Black.copy(alpha = 0.28f),
                            1f to Color.Black.copy(alpha = 0.72f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.34f),
                            0.62f to Color.Transparent
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.Start
            ) {
                if (!settingsManager.isAvatarIconHidden) {
                    HeroAvatar(
                        context = context,
                        avatarFile = avatarFile,
                        avatarTrigger = avatarTrigger,
                        onClick = { showAvatarDialog = true }
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = displayDeviceName.ifBlank { "—" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable { showNameDialog = true }
                        .padding(vertical = 4.dp)
                )
                Spacer(Modifier.height(2.dp))
                val subtitle = settingsManager.customHeroSubtitle.ifBlank {
                    stringResource(R.string.home_hero_mod_by)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.82f),
                    modifier = Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .clickable { showSubtitleDialog = true }
                        .padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroAvatar(
    context: Context,
    avatarFile: java.io.File,
    avatarTrigger: Long,
    onClick: () -> Unit
) {
    val avatarSize = 72.dp
    val customAvatarModifier = Modifier
        .size(avatarSize)
        .clip(CircleShape)
        .background(Color.Black.copy(alpha = 0.25f), CircleShape)
        .clickable(onClick = onClick)
    // Logo app mặc định: không nền tròn xám, kích thước bằng vùng avatar (72dp).
    val defaultLogoModifier = Modifier
        .size(avatarSize)
        .clickable(onClick = onClick)
    if (avatarFile.exists() && avatarTrigger >= 0) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(avatarFile)
                .memoryCacheKey("avatar-$avatarTrigger")
                .diskCacheKey("avatar-$avatarTrigger")
                .build(),
            contentDescription = null,
            modifier = customAvatarModifier,
            contentScale = ContentScale.Crop
        )
    } else {
        val logoResId = context.resources.getIdentifier("kaorios_logo", "drawable", context.packageName)
        if (logoResId != 0) {
            Icon(
                painter = painterResource(id = logoResId),
                contentDescription = null,
                modifier = defaultLogoModifier,
                tint = Color.Unspecified
            )
        } else {
            Icon(
                Icons.Default.Smartphone,
                contentDescription = null,
                modifier = defaultLogoModifier,
                tint = Color.White
            )
        }
    }
}

@Composable
internal fun TextEditDialog(
    title: String,
    hint: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text(hint) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            KaoriosTextButton(onClick = { onConfirm(text) }) { Text("OK") }
        },
        dismissButton = {
            KaoriosTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun HeroImageDialog(
    settingsManager: SettingsManager,
    onDismiss: () -> Unit,
    onVideoTriggerUpdate: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val videoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        settingsManager.getHeroVideoFile().outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    settingsManager.getHeroImageFile().delete()
                    withContext(Dispatchers.Main) {
                        settingsManager.notifyHeroImageUpdated()
                        onVideoTriggerUpdate()
                        // Wait for video to be fully prepared and UI to recompose
                        delay(3000)
                        onDismiss()
                    }
                } catch (e: Exception) {
                }
            }
        }
    }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }
    pendingCropUri?.let { cropUri ->
        HeroImageCropDialog(
            uri = cropUri,
            onDismiss = { pendingCropUri = null },
            onApply = { croppedBitmap ->
                pendingCropUri = null
                scope.launch(Dispatchers.IO) {
                    try {
                        settingsManager.getHeroImageFile().outputStream().use { output ->
                            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
                        }
                        croppedBitmap.recycle()
                        settingsManager.getHeroVideoFile().delete()
                        withContext(Dispatchers.Main) {
                            settingsManager.notifyHeroImageUpdated()
                            onVideoTriggerUpdate()
                            onDismiss()
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        )
    }
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_hero_image_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KaoriosTextButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_hero_pick_gallery))
                }
                KaoriosTextButton(
                    onClick = {
                        videoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Videocam, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_hero_pick_video))
                }
                KaoriosTextButton(
                    onClick = {
                        settingsManager.clearHeroImage()
                        onVideoTriggerUpdate()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.BrokenImage, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.home_hero_reset))
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

// --- Hardware grid ---

@Composable
private fun HardwareGrid(
    ram: RamInfo,
    storage: StorageInfo,
    battery: BatteryInfo,
    weather: WeatherInfo?,
    cpu: CpuInfo,
    systemManager: SystemManager,
    socManufacturer: String
) {
    val currentWeather = weather
    var expandedKey by remember { mutableStateOf<String?>(null) }
    var showMoreDialog by remember { mutableStateOf(false) }
    fun toggle(key: String) {
        expandedKey = if (expandedKey == key) null else key
    }

    if (showMoreDialog) {
        HardwareDetailsDialog(
            onDismiss = { showMoreDialog = false },
            systemManager = systemManager,
            socManufacturer = socManufacturer,
            cpu = cpu,
            ram = ram,
            storage = storage
        )
    }

    val chip = remember(socManufacturer) { HardwareInfo.getSocModel() }
    val ramTotal = HardwareInfo.formatBytes(ram.totalBytes)
    val ramFree = HardwareInfo.formatBytes(ram.availableBytes)
    val storageFree = HardwareInfo.formatBytes(storage.availableBytes)
    val storageTotal = HardwareInfo.formatBytes(storage.totalBytes)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HwRow {
            HardwareMiniCard(
                icon = Icons.Default.Memory,
                label = stringResource(R.string.hw_ram),
                value = stringResource(R.string.hw_storage_plain, ramFree, ramTotal),
                expanded = expandedKey == "ram",
                onClick = { toggle("ram") },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                DetailLine(stringResource(R.string.hw_ram_value, ramFree, ramTotal))
            }
            HardwareMiniCard(
                icon = Icons.Default.Storage,
                label = stringResource(R.string.hw_storage),
                value = stringResource(R.string.hw_storage_plain, storageFree, storageTotal),
                expanded = expandedKey == "storage",
                onClick = { toggle("storage") },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                DetailLine(stringResource(R.string.hw_storage_plain, storageFree, storageTotal))
            }
        }
        HwRow {
            HardwareMiniCard(
                icon = Icons.Default.BatteryFull,
                label = stringResource(R.string.hw_battery),
                value = "${battery.level}%",
                expanded = expandedKey == "battery",
                onClick = { toggle("battery") },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                val status = if (battery.charging) stringResource(R.string.hw_battery_charging) else stringResource(R.string.hw_battery_not_charging)
                DetailLine(status)
                if (battery.temperatureTenthC > 0) {
                    DetailLine(stringResource(R.string.hw_battery_temp, battery.temperatureTenthC / 10f))
                }
                if (battery.voltageMv > 0) {
                    DetailLine(stringResource(R.string.hw_battery_voltage, battery.voltageMv / 1000f))
                }
            }
            HardwareMiniCard(
                icon = Icons.Default.DeveloperBoard,
                label = stringResource(R.string.hw_chip),
                value = chip,
                expanded = expandedKey == "chip",
                onClick = { toggle("chip") },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                DetailLine(chip)
                if (socManufacturer != "—") DetailLine(stringResource(R.string.hw_chip_manufacturer, socManufacturer))
            }
        }
        HwRow {
            val weather = currentWeather
            HardwareMiniCard(
                icon = Icons.Default.WbSunny,
                label = stringResource(R.string.hw_weather),
                value = if (weather != null) stringResource(R.string.hw_weather_temp_humidity, weather.tempC, weather.humidity) else stringResource(R.string.hw_weather_loading),
                expanded = expandedKey == "weather",
                onClick = { toggle("weather") },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                if (weather != null) {
                    DetailLine(weather.description)
                    DetailLine(stringResource(R.string.hw_weather_feels_like, weather.feelsLikeC))
                    DetailLine(stringResource(R.string.hw_weather_humidity, weather.humidity))
                    DetailLine(stringResource(R.string.hw_weather_wind, weather.windKph))
                    if (weather.area.isNotBlank()) DetailLine(weather.area)
                } else {
                    DetailLine(stringResource(R.string.hw_weather_loading))
                }
            }
            HardwareMiniCard(
                icon = Icons.Default.MoreHoriz,
                label = stringResource(R.string.hw_more),
                value = stringResource(R.string.hw_more_desc),
                expanded = false,
                onClick = { showMoreDialog = true },
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) { }
        }
    }
}

/** Row 2 cột, ép chiều cao bằng nhau qua `IntrinsicSize.Min`. */
@Composable
private fun HwRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
        content = content
    )
}

@Composable
private fun HardwareMiniCard(
    icon: ImageVector,
    label: String,
    value: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: @Composable () -> Unit
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 22.dp,
        elevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2
            )
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    detail()
                }
            }
        }
    }
}

@Composable
private fun DetailLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@Composable
internal fun HardwareDetailsDialog(
    onDismiss: () -> Unit,
    systemManager: SystemManager,
    socManufacturer: String,
    cpu: CpuInfo,
    ram: RamInfo,
    storage: StorageInfo
) {
    val context = LocalContext.current
    val display = remember { HardwareInfo.getDisplay(context) }
    val sensors = remember { HardwareInfo.getSensorCount(context) }
    val glEs = remember { HardwareInfo.getOpenGlEsVersion(context) }
    val abis = remember { HardwareInfo.getSupportedAbis() }
    val board = remember { HardwareInfo.getBoard() }
    val hardware = remember { HardwareInfo.getHardwareName() }
    val battery = remember { HardwareInfo.getBattery(context) }

    val pairs = buildList {
        // Chipset / CPU / bo mạch
        add(stringResource(R.string.hw_chip) to HardwareInfo.getSocModel())
        if (socManufacturer != "—") add(stringResource(R.string.hw_chip_manufacturer, socManufacturer) to socManufacturer)
        add(stringResource(R.string.hw_cpu) to stringResource(R.string.hw_cpu_details, cpu.cores, HardwareInfo.formatFrequencyMhz(cpu.maxFreqMhz)))
        add(stringResource(R.string.hw_board) to board)
        add(stringResource(R.string.hw_hardware_name) to hardware)
        add(stringResource(R.string.hw_abis) to abis)
        add(stringResource(R.string.hw_gl_es) to glEs)
        // Memory
        add(stringResource(R.string.hw_ram) to stringResource(R.string.hw_storage_plain, HardwareInfo.formatBytes(ram.availableBytes), HardwareInfo.formatBytes(ram.totalBytes)))
        add(stringResource(R.string.hw_storage) to stringResource(R.string.hw_storage_plain, HardwareInfo.formatBytes(storage.availableBytes), HardwareInfo.formatBytes(storage.totalBytes)))
        // Display
        add(stringResource(R.string.hw_screen_resolution) to stringResource(R.string.hw_resolution_px, display.widthPx, display.heightPx))
        add(stringResource(R.string.hw_screen_refresh) to stringResource(R.string.hw_refresh_hz, display.refreshHz))
        add(stringResource(R.string.hw_screen_density) to stringResource(R.string.hw_density_dpi, display.densityDpi))
        if (display.diagonalInch > 0f) add(stringResource(R.string.hw_screen_diagonal) to stringResource(R.string.hw_diagonal_inch, display.diagonalInch))
        add(stringResource(R.string.hw_screen_ratio) to display.ratio)
        add(stringResource(R.string.hw_screen_hdr) to display.hdrCapabilities)
        // Battery
        add(stringResource(R.string.hw_battery) to "${battery.level}% · ${if (battery.charging) stringResource(R.string.hw_battery_charging) else stringResource(R.string.hw_battery_not_charging)}")
        if (battery.temperatureTenthC > 0) add(stringResource(R.string.hw_battery) + " — " + "temp" to stringResource(R.string.hw_battery_temp, battery.temperatureTenthC / 10f))
        if (battery.voltageMv > 0) add(stringResource(R.string.hw_battery) + " — " + "V" to stringResource(R.string.hw_battery_voltage, battery.voltageMv / 1000f))
        // Sensors
        add(stringResource(R.string.hw_sensors) to stringResource(R.string.hw_sensors_count, sensors))
    }
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hw_more_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pairs.forEach { (label, value) ->
                    Column {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = value.ifBlank { "—" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

// --- Software info card ---

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SoftwareInfoCard(systemManager: SystemManager) {
    val uiStyle = LocalUiStyle.current
    // Dải gradient trên software card chỉ áp cho Gradient theme — Liquid Glass thật dùng refraction
    // của backdrop thay vì gradient band, nên ở LIQUID_GLASS để false để card giữ tông kính.
    val hasGradientBand = uiStyle == UiStyle.GRADIENT
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 28.dp,
        elevation = 8.dp
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (hasGradientBand) {
                val dark = isSystemInDarkTheme()
                val bandBrush = softwareHeaderGradientBrush()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .graphicsLayer { alpha = if (dark) 0.55f else 0.65f }
                        .background(bandBrush)
                        .drawWithContent {
                            drawContent()
                            val bg = if (dark) Color(0xFF1C1C1E) else Color.White
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.7f to Color.Transparent,
                                    1f to bg.copy(alpha = 0.85f)
                                )
                            )
                        }
                )
            }
            Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Text(
                    text = stringResource(R.string.home_software_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.home_software_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Chừa thêm chỗ cho band chỉ khi thực sự có gradient; ở Floating bỏ qua để title sát brand.
                Spacer(Modifier.height(if (hasGradientBand) 96.dp else 12.dp))
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
                SoftwareInfoList(systemManager = systemManager)
            }
        }
    }
}

/**
 * Danh sách dòng thông tin phần mềm (dùng chung Oxygen card và HyperOS card).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SoftwareInfoList(systemManager: SystemManager) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val s = remember(systemManager, context) {
        HomeSessionCache.getSoftwareSnapshot(systemManager, context)
    }
    SoftwareRow(Icons.Default.Android, stringResource(R.string.brand), s.brand, clipboardManager, context)
    SoftwareRow(Icons.Default.PhoneAndroid, stringResource(R.string.manufacturer), s.manufacturer, clipboardManager, context)
    SoftwareRow(Icons.Default.DeveloperBoard, stringResource(R.string.product), s.product, clipboardManager, context)
    SoftwareRow(Icons.Default.Terminal, stringResource(R.string.codename), s.codename, clipboardManager, context)
    SoftwareRow(Icons.Default.Smartphone, stringResource(R.string.device_model), s.deviceModel, clipboardManager, context)
    SoftwareRow(Icons.Default.Android, "Android", s.androidLine, clipboardManager, context)
    SoftwareRow(Icons.Default.Security, stringResource(R.string.hw_security_patch_label), s.securityPatch, clipboardManager, context)
    SoftwareRow(Icons.Default.Terminal, stringResource(R.string.kernel), s.kernel, clipboardManager, context)
    SoftwareRow(Icons.Default.Tag, stringResource(R.string.sw_build_id), s.buildId, clipboardManager, context)
    SoftwareRow(Icons.Default.Build, stringResource(R.string.sw_build_display), s.buildDisplay, clipboardManager, context, smallValue = true)
    SoftwareRow(Icons.Default.Build, stringResource(R.string.sw_build_type), s.buildType, clipboardManager, context)
    SoftwareRow(Icons.Default.Sell, stringResource(R.string.sw_build_tags), s.buildTags, clipboardManager, context)
    SoftwareRow(Icons.Default.Schedule, stringResource(R.string.sw_build_time), s.buildTime, clipboardManager, context)
    SoftwareRow(Icons.Default.Computer, stringResource(R.string.sw_build_host), s.buildHost, clipboardManager, context)
    SoftwareRow(Icons.Default.Person, stringResource(R.string.sw_build_user), s.buildUser, clipboardManager, context)
    SoftwareRow(Icons.Default.Tag, stringResource(R.string.sw_incremental), s.incremental, clipboardManager, context)
    SoftwareRow(Icons.Default.Android, stringResource(R.string.sw_codename), s.versionCodename, clipboardManager, context)
    if (s.baseOs.isNotBlank()) {
        SoftwareRow(Icons.Default.Layers, stringResource(R.string.sw_base_os), s.baseOs, clipboardManager, context)
    }
    SoftwareRow(Icons.Default.SignalCellularAlt, stringResource(R.string.sw_radio), s.radio, clipboardManager, context)
    SoftwareRow(Icons.Default.Terminal, stringResource(R.string.sw_jvm), s.jvm, clipboardManager, context)
    SoftwareRow(Icons.Default.Language, stringResource(R.string.sw_locale), s.locale, clipboardManager, context)
    SoftwareRow(Icons.Default.AccessTime, stringResource(R.string.sw_timezone), s.timezone, clipboardManager, context)
    SoftwareRow(
        Icons.Default.Fingerprint,
        stringResource(R.string.fingerprint),
        s.fingerprint,
        clipboardManager,
        context,
        smallValue = true
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SoftwareRow(
    icon: ImageVector,
    label: String,
    value: String,
    clipboardManager: androidx.compose.ui.platform.ClipboardManager,
    context: Context,
    smallValue: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClick = {
                    clipboardManager.setText(AnnotatedString(value))
                    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                }
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = if (smallValue) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Gom [LocationManager.getLastKnownLocation] từ nhiều provider (kể cả [LocationManager.PASSIVE_PROVIDER]) để dễ có tọa độ phục vụ Open-Meteo.
 */
@SuppressLint("MissingPermission")
private fun resolveBestLastKnownLocation(
    context: Context,
    locationPermissionGranted: Boolean
): Pair<Double?, Double?> {
    if (!locationPermissionGranted) return Pair(null, null)
    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            if (provider != LocationManager.PASSIVE_PROVIDER && !lm.isProviderEnabled(provider)) continue
            val loc = lm.getLastKnownLocation(provider) ?: continue
            if (best == null || loc.time > best.time) best = loc
        }
        val b = best ?: return Pair(null, null)
        Pair(b.latitude, b.longitude)
    } catch (_: SecurityException) {
        Pair(null, null)
    }
}

@Composable
private fun HeroImageCropDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onApply: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(uri) { mutableStateOf(false) }
    var scale by remember(uri) { mutableStateOf(1f) }
    var offsetX by remember(uri) { mutableStateOf(0f) }
    var offsetY by remember(uri) { mutableStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(uri) {
        val loaded = withContext(Dispatchers.IO) { loadRotatedBitmap(context, uri, 2048) }
        if (loaded == null) {
            loadFailed = true
        } else {
            sourceBitmap = loaded
        }
    }

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cắt ảnh nền (16:10)") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Kéo và phóng to/thu nhỏ để chọn vùng ảnh 16:10 không bị viền đen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                        )
                        .onSizeChanged { boxSize = it }
                        .pointerInput(sourceBitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val bmp = sourceBitmap ?: return@detectTransformGestures
                                if (boxSize.width <= 0 || boxSize.height <= 0) return@detectTransformGestures
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                val baseScale = maxOf(
                                    boxSize.width.toFloat() / bmp.width,
                                    boxSize.height.toFloat() / bmp.height
                                )
                                val dispW = bmp.width * baseScale * newScale
                                val dispH = bmp.height * baseScale * newScale
                                val maxX = ((dispW - boxSize.width) / 2f).coerceAtLeast(0f)
                                val maxY = ((dispH - boxSize.height) / 2f).coerceAtLeast(0f)
                                scale = newScale
                                offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = sourceBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    } else if (loadFailed) {
                        Text("Không đọc được ảnh", color = MaterialTheme.colorScheme.error)
                    } else {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(
                enabled = sourceBitmap != null && boxSize.width > 0 && boxSize.height > 0,
                onClick = {
                    val bmp = sourceBitmap ?: return@KaoriosTextButton
                    if (boxSize.width <= 0 || boxSize.height <= 0) return@KaoriosTextButton
                    scope.launch(Dispatchers.Default) {
                        val baseScale = maxOf(
                            boxSize.width.toFloat() / bmp.width,
                            boxSize.height.toFloat() / bmp.height
                        )
                        val totalScale = baseScale * scale
                        val dispW = bmp.width * totalScale
                        val dispH = bmp.height * totalScale
                        val leftOnDisp = (dispW - boxSize.width) / 2f - offsetX
                        val topOnDisp = (dispH - boxSize.height) / 2f - offsetY

                        val cropX = (leftOnDisp / totalScale).toInt().coerceIn(0, bmp.width - 1)
                        val cropY = (topOnDisp / totalScale).toInt().coerceIn(0, bmp.height - 1)
                        val cropW = (boxSize.width / totalScale).toInt().coerceIn(1, bmp.width - cropX)
                        val cropH = (boxSize.height / totalScale).toInt().coerceIn(1, bmp.height - cropY)

                        val cropped = Bitmap.createBitmap(bmp, cropX, cropY, cropW, cropH)
                        val maxOutW = 1600
                        val finalBmp = if (cropped.width > maxOutW) {
                            val outH = (cropped.height.toFloat() * maxOutW / cropped.width).toInt().coerceAtLeast(1)
                            val scaled = Bitmap.createScaledBitmap(cropped, maxOutW, outH, true)
                            if (scaled !== cropped) cropped.recycle()
                            scaled
                        } else {
                            cropped
                        }
                        withContext(Dispatchers.Main) {
                            onApply(finalBmp)
                        }
                    }
                }
            ) {
                Text("Áp dụng")
            }
        },
        dismissButton = {
            KaoriosTextButton(
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun loadRotatedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val orientation = context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return raw
        }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        rotated
    } catch (_: Exception) {
        null
    }
}
