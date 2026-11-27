package com.kousei.kaorios.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import android.net.Uri
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.runtime.CompositionLocalProvider
import com.kousei.kaorios.ui.liquid.KaoriosDialog
import com.kousei.kaorios.ui.liquid.KaoriosTextButton
import com.kousei.kaorios.ui.theme.LocalAppWallpaperActive
import com.kousei.kaorios.ui.theme.LocalCardDimAmount
import com.kousei.kaorios.ui.theme.LocalGradientCardsEnabled
import com.kousei.kaorios.ui.theme.LocalUiStyle
import com.kousei.kaorios.ui.theme.UiStyle
import com.kousei.kaorios.ui.theme.isGlassStyle
import com.kousei.kaorios.ui.glass.GlassCard
import com.kousei.kaorios.ui.glass.GlassSurface
import com.kousei.kaorios.ui.components.FloatingTabBar
import com.kousei.kaorios.ui.components.FloatingTabItem
import com.kousei.kaorios.ui.haptics.LocalHapticSelectionEnabled
import com.kousei.kaorios.ui.haptics.performKaoriosSelectionHaptic
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import androidx.compose.ui.platform.LocalView
import com.kousei.kaorios.ui.theme.appScaffoldContainerColor
import com.kousei.kaorios.ui.theme.appTopBarContainerColor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.activity.ComponentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import android.content.Intent
import com.kousei.kaorios.MainActivity
import com.kousei.kaorios.R
import com.kousei.kaorios.system.AttestationHelper
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.payload.viewmodel.PayloadDumperViewModel
import com.kousei.kaorios.ui.screens.KeyboxStatusViewModel
import com.kousei.kaorios.system.SystemManager
import kotlinx.coroutines.Dispatchers
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun KaoriosCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    KaoriosShapedCard(modifier = modifier, content = content)
}

@Composable
fun KaoriosShapedCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalUiStyle.current
    if (isGlassStyle(style)) {
        GlassCard(modifier = modifier, shape = shape, content = content)
        return
    }
    val dim = LocalCardDimAmount.current
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val alpha = (1f - dim * 0.88f).coerceIn(0.12f, 1f)
    val stableContentColor = MaterialTheme.colorScheme.onSurface
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = base.copy(alpha = alpha)
        ),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        val columnScope = this
        CompositionLocalProvider(LocalContentColor provides stableContentColor) {
            with(columnScope) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    hostActivity: ComponentActivity,
    systemManager: SystemManager,
    settingsManager: SettingsManager,
    onExitApp: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val payloadDumperViewModel: PayloadDumperViewModel = viewModel(hostActivity)
    var showRebootDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var showSyncLog by remember { mutableStateOf(false) }
    if (showSyncLog) DataSyncLogDialog(systemManager, onDismiss = { showSyncLog = false })
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var showTitle by remember { mutableStateOf(true) }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            showTitle = !showTitle
        }
    }

    LaunchedEffect(systemManager, settingsManager.isFallbackEnabled) {
        systemManager.detectBackendWithHelper(probeRootIfNeeded = settingsManager.isFallbackEnabled)
    }

    val openLink = { url: String ->
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Không thể mở link", Toast.LENGTH_SHORT).show()
        }
    }

    if (showSyncDialog) {
        val syncView = LocalView.current
        val syncHaptic = settingsManager.isHapticEnabled
        KaoriosDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text(stringResource(R.string.sync_data_title)) },
            text = { Text(stringResource(R.string.sync_data_desc)) },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    syncView.performKaoriosSelectionHaptic(syncHaptic)
                    showSyncDialog = false
                    showSyncLog = true
                }) {
                    Text(stringResource(R.string.sync))
                }
            },
            dismissButton = {
                KaoriosTextButton(onClick = {
                    syncView.performKaoriosSelectionHaptic(syncHaptic)
                    showSyncDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showExitConfirmDialog) {
        val exitView = LocalView.current
        val exitHaptic = settingsManager.isHapticEnabled
        KaoriosDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text(stringResource(R.string.exit_app_title)) },
            text = { Text(stringResource(R.string.exit_app_message)) },
            confirmButton = {
                KaoriosTextButton(onClick = {
                    exitView.performKaoriosSelectionHaptic(exitHaptic)
                    onExitApp()
                }) {
                    Text(stringResource(R.string.exit_app_confirm))
                }
            },
            dismissButton = {
                KaoriosTextButton(onClick = {
                    exitView.performKaoriosSelectionHaptic(exitHaptic)
                    showExitConfirmDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            )
        )
    }

    BackHandler(
        enabled = !showSyncDialog && !showRebootDialog && !showInfoDialog
    ) {
        if (showExitConfirmDialog) {
            showExitConfirmDialog = false
        } else {
            showExitConfirmDialog = true
        }
    }

    if (showRebootDialog) {
        RebootDialog(
            onDismiss = { showRebootDialog = false },
            onReboot = { reason ->
                showRebootDialog = false
                systemManager.reboot(reason)
            }
        )
    }

    if (showInfoDialog) {
        SystemInfoDialog(
            systemManager = systemManager,
            onDismiss = { showInfoDialog = false }
        )
    }

    val wallpaperFile = settingsManager.getWallpaperFile()
    val wallpaperTrigger = settingsManager.wallpaperUpdateTrigger
    val hasWallpaper = remember(wallpaperTrigger) { wallpaperFile.exists() }

    val currentUiStyle = settingsManager.uiStyle
    CompositionLocalProvider(
        LocalAppWallpaperActive provides hasWallpaper,
        LocalCardDimAmount provides settingsManager.cardDimAmount,
        LocalGradientCardsEnabled provides settingsManager.isGradientCardsEnabled,
        LocalHapticSelectionEnabled provides settingsManager.isHapticEnabled
    ) {
        if (isGlassStyle(currentUiStyle)) {
            GlassMainLayout(
                hostActivity = hostActivity,
                systemManager = systemManager,
                settingsManager = settingsManager,
                pagerState = pagerState,
                payloadDumperViewModel = payloadDumperViewModel,
                onRequestSync = { showSyncDialog = true },
                onShowInfo = { showInfoDialog = true },
                onShowReboot = { showRebootDialog = true },
                showTitle = showTitle,
                openLink = openLink
            )
            return@CompositionLocalProvider
        }
        val haptic = rememberKaoriosHapticCallback()
        val topBarBg = appTopBarContainerColor()
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            )
            if (hasWallpaper) {
                val blurDp = (settingsManager.wallpaperDimAmount * 25f).dp
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(wallpaperFile)
                        .memoryCacheKey(wallpaperTrigger.toString())
                        .diskCacheKey(wallpaperTrigger.toString())
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blurDp.value > 0f) Modifier.blur(blurDp) else Modifier),
                    contentScale = ContentScale.Crop
                )
            }
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
            Column(
                modifier = Modifier
                    .then(if (hasWallpaper) Modifier else Modifier.background(topBarBg))
                    .statusBarsPadding()
            ) {
                val topCardShape = RoundedCornerShape(12.dp)
                val cardDim = LocalCardDimAmount.current
                val topBarCardColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = (1f - cardDim * 0.88f).coerceIn(0.12f, 1f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(topCardShape)
                        .background(topBarCardColor, topCardShape)
                        .border(
                            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            topCardShape
                        )
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                                IconButton(onClick = {
                                    haptic()
                                    showSyncDialog = true
                                }, modifier = Modifier.size(24.dp)) {
                                    Icon(painterResource(R.drawable.kaorios_logo), null, modifier = Modifier.size(22.dp), tint = Color.Unspecified)
                                }
                            }
                            VerticalDivider(modifier = Modifier.height(24.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                AnimatedContent(
                                    targetState = showTitle,
                                    transitionSpec = {
                                        if (targetState) {
                                            (slideInVertically(animationSpec = tween(500)) { height -> height } + fadeIn(animationSpec = tween(500))).togetherWith(
                                                slideOutVertically(animationSpec = tween(500)) { height -> -height } + fadeOut(animationSpec = tween(500)))
                                        } else {
                                            (slideInVertically(animationSpec = tween(500)) { height -> -height } + fadeIn(animationSpec = tween(500))).togetherWith(
                                                slideOutVertically(animationSpec = tween(500)) { height -> height } + fadeOut(animationSpec = tween(500)))
                                        }
                                    },
                                    label = "TitleAnimation"
                                ) { isTitle ->
                                    if (isTitle) {
                                        Text(
                                            text = stringResource(R.string.app_name), 
                                            style = MaterialTheme.typography.titleMedium, 
                                            fontWeight = FontWeight.Bold, 
                                            color = MaterialTheme.colorScheme.primary,
                                            letterSpacing = 1.sp
                                        )
                                    } else {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // GitHub
                                            val githubResId = context.resources.getIdentifier("github", "drawable", context.packageName)
                                            IconButton(
                                                onClick = {
                                                    haptic()
                                                    openLink("https://github.com/hzzmonetvn/Kaorios-Toolbox")
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                if (githubResId != 0) {
                                                    Icon(painterResource(id = githubResId), null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                                } else {
                                                    Icon(Icons.Default.Code, null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }

                                            // Telegram Channel
                                            val telegramResId = context.resources.getIdentifier("telegram", "drawable", context.packageName)
                                            IconButton(
                                                onClick = {
                                                    haptic()
                                                    openLink("https://t.me/KaoriosToolbox")
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                if (telegramResId != 0) {
                                                    Icon(painterResource(id = telegramResId), null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                                } else {
                                                    Icon(Icons.Default.Send, null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }

                                            // Telegram Discussion (Chat)
                                            IconButton(
                                                onClick = {
                                                    haptic()
                                                    openLink("https://t.me/KariosToolboxDiscussion")
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Default.Forum, null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                            VerticalDivider(modifier = Modifier.height(24.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Row(modifier = Modifier.width(80.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    haptic()
                                    showInfoDialog = true
                                }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Info, null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                                VerticalDivider(modifier = Modifier.height(16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                IconButton(onClick = {
                                    haptic()
                                    showRebootDialog = true
                                }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(23.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        SecondaryTabRow(
                            selectedTabIndex = pagerState.currentPage,
                            modifier = Modifier.height(48.dp),
                            containerColor = Color.Transparent,
                            divider = {}
                        ) {
                            TabItemSmall(pagerState.currentPage == 0, { scope.launch { pagerState.animateScrollToPage(0) } }, Icons.Default.Home, stringResource(R.string.tab_home))
                            TabItemSmall(pagerState.currentPage == 1, { scope.launch { pagerState.animateScrollToPage(1) } }, Icons.Default.Build, stringResource(R.string.tab_tools))
                            TabItemSmall(pagerState.currentPage == 2, { scope.launch { pagerState.animateScrollToPage(2) } }, Icons.Default.Settings, stringResource(R.string.tab_settings))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.padding(innerPadding),
            beyondViewportPageCount = 2
        ) { page ->
            when (page) {
                0 -> HomeScreen(systemManager, settingsManager)
                1 -> ToolsNavigationWrapper(
                    systemManager = systemManager,
                    settingsManager = settingsManager,
                    onRequestSync = { showSyncDialog = true },
                    payloadDumperViewModel = payloadDumperViewModel
                )
                2 -> SettingsScreen(systemManager, settingsManager)
            }
        }
    }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlassMainLayout(
    hostActivity: ComponentActivity,
    systemManager: SystemManager,
    settingsManager: SettingsManager,
    pagerState: androidx.compose.foundation.pager.PagerState,
    payloadDumperViewModel: PayloadDumperViewModel,
    onRequestSync: () -> Unit,
    onShowInfo: () -> Unit,
    onShowReboot: () -> Unit,
    showTitle: Boolean,
    openLink: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()
    val scope = rememberCoroutineScope()

    val tabItems = listOf(
        FloatingTabItem(Icons.Default.Home, stringResource(R.string.tab_home)),
        FloatingTabItem(Icons.Default.Build, stringResource(R.string.tab_tools)),
        FloatingTabItem(Icons.Default.Settings, stringResource(R.string.tab_settings))
    )

    val wallpaperFile = settingsManager.getWallpaperFile()
    val wallpaperTrigger = settingsManager.wallpaperUpdateTrigger
    val hasWallpaper = remember(wallpaperTrigger) { wallpaperFile.exists() }

    val uiStyle = LocalUiStyle.current

    /**
     * Một backdrop duy nhất cho cả Floating / Gradient / Liquid Glass: capture **CHỈ** lớp nền
     * (wallpaper + gradient), KHÔNG capture content (pager + cards).
     *
     * Lý do: nếu backdrop bọc cả content thì mỗi lần pager swipe, RenderThread phải record lại
     * toàn bộ content layer (bao gồm mọi drawBackdrop của card) → rất nặng, gây "vuốt không
     * mượt". Ngoài ra, nếu card trong content đọc từ backdrop đó thì stack overflow
     * (`SkiaDisplayList::prepareListAndChildren` đệ quy vô hạn).
     *
     * Bằng cách chỉ capture nền:
     *  - Tab bar (LiquidBottomTabs / FloatingTabBar) vẽ refraction của nền — đủ đẹp.
     *  - Card (GlassCard → LiquidCard) đọc cùng backdrop, refract nền qua mình, không đệ quy.
     *  - Pager swipe không trigger re-record backdrop → mượt.
     */
    val bgBackdrop = rememberLayerBackdrop()
    val isGlassUi = uiStyle == UiStyle.FLOATING || uiStyle == UiStyle.GRADIENT ||
            uiStyle == UiStyle.LIQUID_GLASS
    val liquidBackdropForChildren =
        if (uiStyle == UiStyle.LIQUID_GLASS) bgBackdrop else null
    val usesLiquidNav = uiStyle == UiStyle.FLOATING || uiStyle == UiStyle.LIQUID_GLASS
    val dockContentBackdrop = if (usesLiquidNav) rememberLayerBackdrop() else null
    val navBackdrop = if (dockContentBackdrop != null) rememberCombinedBackdrop(bgBackdrop, dockContentBackdrop) else bgBackdrop

    Box(modifier = Modifier.fillMaxSize()) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.kousei.kaorios.ui.liquid.LocalLiquidBackdrop provides liquidBackdropForChildren
        ) {
            // Lớp nền — được capture bởi bgBackdrop. Cards/tab bar đọc từ đây.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isGlassUi) Modifier.layerBackdrop(bgBackdrop) else Modifier)
            ) {
                if (hasWallpaper) {
                    val blurDp = (settingsManager.wallpaperDimAmount * 25f).dp
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(wallpaperFile)
                            .memoryCacheKey("appwall-$wallpaperTrigger")
                            .diskCacheKey("appwall-$wallpaperTrigger")
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (blurDp.value > 0f) Modifier.blur(blurDp) else Modifier),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    when (uiStyle) {
                        UiStyle.LIQUID_GLASS -> LiquidBackgroundGradient()
                        UiStyle.GRADIENT -> Box(Modifier.fillMaxSize().background(com.kousei.kaorios.ui.glass.appGradientBrush()))
                        UiStyle.FLOATING -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    }
                }
            }
            // Content **NGOÀI** layer bgBackdrop — swipe/scroll mượt, không gây re-record
            // background pixel data; cards đọc backdrop mà KHÔNG bị capture lại → không đệ quy.
            // Floating và Liquid Glass bọc content bởi dockContentBackdrop riêng để thanh nav
            // refract được content bên dưới mà không làm card tự sample chính nó.
            GlassSurface(
                modifier = if (dockContentBackdrop != null) Modifier.layerBackdrop(dockContentBackdrop) else Modifier
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    GlassTopActions(
                        showTitle = showTitle,
                        onSyncClick = onRequestSync,
                        onInfoClick = onShowInfo,
                        onRebootClick = onShowReboot,
                        onLogoClick = onRequestSync,
                        onGitHubClick = { openLink("https://github.com/hzzmonetvn/Kaorios-Toolbox") },
                        onTelegramClick = { openLink("https://t.me/KaoriosToolbox") },
                        onForumClick = { openLink("https://t.me/KariosToolboxDiscussion") }
                    )
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f),
                        beyondViewportPageCount = 2
                    ) { page ->
                        when (page) {
                            0 -> HomeFloatingScreen(systemManager, settingsManager)
                            1 -> ToolsNavigationWrapper(
                                systemManager = systemManager,
                                settingsManager = settingsManager,
                                onRequestSync = onRequestSync,
                                payloadDumperViewModel = payloadDumperViewModel
                            )
                            2 -> SettingsGroupedScreen(systemManager, settingsManager)
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
            // Cả ba glass style (Floating / Gradient / Liquid Glass) đều dùng LiquidBottomTabs
            // để thống nhất cảm giác + đủ mượt do backdrop đã tách khỏi content.
            if (isGlassUi) {
                // `LiquidBottomTabs` mới (đã fork từ catalog) nhận Float: vị trí indicator đồng bộ
                // mượt với pager — dùng `currentPage + currentPageOffsetFraction` để indicator
                // lướt theo swipe. `onTabSelected` chỉ fire khi user DRAG pill; tap tab được xử
                // lý bởi `LiquidBottomTab.onClick`. Khi user tap: `animateScrollToPage(index)` →
                // pagerState update → selectedTabIndex lambda tự cập nhật → indicator lướt theo.
                LiquidBottomTabs(
                    selectedTabIndex = {
                        pagerState.currentPage + pagerState.currentPageOffsetFraction
                    },
                    onTabSelected = { index ->
                        if (pagerState.currentPage != index) {
                            scope.launch { pagerState.animateScrollToPage(index) }
                        }
                    },
                    backdrop = navBackdrop,
                    tabsCount = tabItems.size,
                    containerAlpha = if (usesLiquidNav) 0.15f else 0.4f,
                    // `horizontal = 32dp` thu gọn thanh nav — trước đây dùng 16dp, thanh chiếm
                    // gần hết chiều rộng màn, nhìn hơi dài. 32dp mỗi bên → shortened ~32dp tổng.
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 32.dp, vertical = 8.dp)
                ) {
                    tabItems.forEachIndexed { index, item ->
                        LiquidBottomTab(
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            }
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else {
                // MD3 giữ FloatingTabBar cũ.
                FloatingTabBar(
                    items = tabItems,
                    selectedIndex = pagerState.currentPage,
                    backdrop = null,
                    onTabSelected = { index ->
                        scope.launch { pagerState.animateScrollToPage(index) }
                    }
                )
            }
        }
    }
}

/**
 * Gradient nền cho Liquid Glass khi không có wallpaper. Tách riêng để tránh dùng
 * `Modifier.background` qua FQN trong biểu thức (lỗi parse Kotlin) và giúp Compose re-skip khi
 * dark-mode không đổi.
 */
@Composable
private fun LiquidBackgroundGradient() {
    val dark = com.kousei.kaorios.ui.theme.LocalIsAppDarkTheme.current
    // Một thang trung tính, ba bậc: đổi độ sáng, không đổi hue.
    val brush = if (dark) {
        androidx.compose.ui.graphics.Brush.linearGradient(
            0f to androidx.compose.ui.graphics.Color(0xFF0A0A0C),
            0.5f to androidx.compose.ui.graphics.Color(0xFF111114),
            1f to androidx.compose.ui.graphics.Color(0xFF17171B)
        )
    } else {
        androidx.compose.ui.graphics.Brush.linearGradient(
            0f to androidx.compose.ui.graphics.Color(0xFFF8F9FB),
            0.5f to androidx.compose.ui.graphics.Color(0xFFF2F3F6),
            1f to androidx.compose.ui.graphics.Color(0xFFEBEDF1)
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush)
    )
}

@Composable
private fun GlassTopActions(
    showTitle: Boolean,
    onSyncClick: () -> Unit,
    onInfoClick: () -> Unit,
    onRebootClick: () -> Unit,
    onLogoClick: () -> Unit,
    onGitHubClick: () -> Unit,
    onTelegramClick: () -> Unit,
    onForumClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = rememberKaoriosHapticCallback()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Logo + app name
        IconButton(
            onClick = {
                haptic()
                onLogoClick()
            },
            modifier = Modifier.size(36.dp)
        ) {
            Icon(painterResource(R.drawable.kaorios_logo), null, modifier = Modifier.size(22.dp), tint = Color.Unspecified)
        }
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = showTitle,
            transitionSpec = {
                if (targetState) {
                    (slideInVertically(animationSpec = tween(500)) { height -> height } + fadeIn(animationSpec = tween(500))).togetherWith(
                        slideOutVertically(animationSpec = tween(500)) { height -> -height } + fadeOut(animationSpec = tween(500)))
                } else {
                    (slideInVertically(animationSpec = tween(500)) { height -> -height } + fadeIn(animationSpec = tween(500))).togetherWith(
                        slideOutVertically(animationSpec = tween(500)) { height -> height } + fadeOut(animationSpec = tween(500)))
                }
            },
            label = "GlassTitleAnimation",
            modifier = Modifier.weight(1f)
        ) { isTitle ->
            if (isTitle) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacing = 1.sp
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val githubResId = context.resources.getIdentifier("github", "drawable", context.packageName)
                    IconButton(onClick = { haptic(); onGitHubClick() }, modifier = Modifier.size(28.dp)) {
                        if (githubResId != 0) {
                            Icon(painterResource(id = githubResId), null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Icon(Icons.Default.Code, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    val telegramResId = context.resources.getIdentifier("telegram", "drawable", context.packageName)
                    IconButton(onClick = { haptic(); onTelegramClick() }, modifier = Modifier.size(28.dp)) {
                        if (telegramResId != 0) {
                            Icon(painterResource(id = telegramResId), null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                        } else {
                            Icon(Icons.Default.Send, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    IconButton(onClick = { haptic(); onForumClick() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Forum, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        GlassActionPill(icon = Icons.Default.Sync, onClick = { haptic(); onSyncClick() })
        Spacer(Modifier.width(6.dp))
        GlassActionPill(icon = Icons.Default.Info, onClick = { haptic(); onInfoClick() })
        Spacer(Modifier.width(6.dp))
        GlassActionPill(icon = Icons.Default.RestartAlt, onClick = { haptic(); onRebootClick() })
    }
}

@Composable
private fun GlassActionPill(icon: ImageVector, onClick: () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val container = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val border = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container, RoundedCornerShape(12.dp))
            .border(BorderStroke(0.6.dp, border), RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = null),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SystemInfoDialog(systemManager: SystemManager, onDismiss: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var isAttestationUnlocked by remember { mutableStateOf<Boolean?>(null) }
    var attestationBootHash by remember { mutableStateOf<String?>("...") }
    var seLinuxStatus by remember { mutableStateOf("...") }
    var teeStatus by remember { mutableStateOf("...") }
    
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            isAttestationUnlocked = AttestationHelper.isBootloaderUnlocked()
            attestationBootHash = AttestationHelper.getVerifiedBootHash() ?: "null"
            seLinuxStatus = systemManager.getSELinuxStatus()
            teeStatus = AttestationHelper.checkTeeStatus()
        }
    }

    val devOptions = systemManager.getGlobalString("development_settings_enabled", "0") == "1"
    val adbEnabled = systemManager.getGlobalString("adb_enabled", "0") == "1"
    val isDevOrAdbEnabled = devOptions || adbEnabled

    val props = listOf(
        "ro.boot.flash.locked",
        "ro.secureboot.lockstate",
        "ro.boot.realme.lockstate",
        "ro.boot.vbmeta.device_state",
        "vendor.boot.verifiedbootstate",
        "ro.boot.verifiedbootstate",
        "ro.boot.veritymode",
        "vendor.boot.vbmeta.device_state",
        "sys.oem_unlock_allowed",
        "ro.crypto.state",
        "ro.boot.selinux",
        "ro.boot.vbmeta.digest"
    )

    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.system_info)) },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                item {
                    val attestationStatus = when (isAttestationUnlocked) {
                        null -> "..."
                        true -> stringResource(R.string.status_unlocked)
                        false -> stringResource(R.string.status_locked)
                    }
                    val devStatus = if (isDevOrAdbEnabled) stringResource(R.string.status_enabled) else stringResource(R.string.status_disabled)
                    
                    val displayTeeStatus = if (teeStatus == "Working") stringResource(R.string.status_working) else stringResource(R.string.status_broken)

                    Text(
                        "${stringResource(R.string.bootloader_attestation)}: $attestationStatus",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${stringResource(R.string.tee_status)}: $displayTeeStatus",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${stringResource(R.string.developer_options)}: $devStatus",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${stringResource(R.string.selinux_status)}: $seLinuxStatus",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                }
                items(props) { prop ->
                    val rawValue = systemManager.getProp(prop, "null")
                    val displayValue = if (rawValue.isEmpty()) "null" else rawValue
                    
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    haptic()
                                    clipboardManager.setText(AnnotatedString(displayValue))
                                    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                                },
                                onLongClick = {
                                    haptic()
                                    clipboardManager.setText(AnnotatedString(prop))
                                    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                                }
                            )
                            .padding(vertical = 6.dp)
                    ) {
                        Text(prop, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(displayValue, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }

                    // Thêm phần hiển thị Boot Hash Attestation ngay dưới ro.boot.vbmeta.digest
                    if (prop == "ro.boot.vbmeta.digest") {
                        val isHashOk = displayValue != "null" && attestationBootHash != "null" && displayValue.equals(attestationBootHash, ignoreCase = true)
                        val hashStatusTitle = if (isHashOk) stringResource(R.string.boot_hash_status_ok) else stringResource(R.string.boot_hash_status_failed)
                        val hashStatusColor = if (isHashOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        haptic()
                                        clipboardManager.setText(AnnotatedString(attestationBootHash ?: "null"))
                                        Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                                    },
                                    onLongClick = {
                                        haptic()
                                        clipboardManager.setText(AnnotatedString(hashStatusTitle))
                                        Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
                                    }
                                )
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = hashStatusTitle, 
                                style = MaterialTheme.typography.labelMedium, 
                                color = hashStatusColor
                            )
                            Text(
                                text = attestationBootHash ?: "null", 
                                style = MaterialTheme.typography.bodyMedium, 
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            KaoriosTextButton(onClick = {
                haptic()
                onDismiss()
            }) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
fun RebootDialog(onDismiss: () -> Unit, onReboot: (String?) -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reboot)) },
        text = {
            Column {
                RebootOption(stringResource(R.string.reboot_system), null, onReboot)
                RebootOption(stringResource(R.string.reboot_recovery), "recovery", onReboot)
                RebootOption(stringResource(R.string.reboot_bootloader), "bootloader", onReboot)
            }
        },
        confirmButton = {
            KaoriosTextButton(onClick = {
                haptic()
                onDismiss()
            }) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun RebootOption(label: String, reason: String?, onClick: (String?) -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosTextButton(onClick = {
        haptic()
        onClick(reason)
    }, modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun TabItemSmall(selected: Boolean, onClick: () -> Unit, icon: ImageVector, text: String) {
    val view = LocalView.current
    val hapticOn = LocalHapticSelectionEnabled.current
    Tab(
        selected = selected,
        onClick = {
            view.performKaoriosSelectionHaptic(hapticOn)
            onClick()
        },
        modifier = Modifier.height(48.dp),
        selectedContentColor = MaterialTheme.colorScheme.primary,
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, null, modifier = Modifier.size(18.dp), tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(2.dp)) 
            Text(text, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) 
        }
    }
}

@Composable
fun ToolsNavigationWrapper(
    systemManager: SystemManager,
    settingsManager: SettingsManager,
    onRequestSync: () -> Unit,
    payloadDumperViewModel: PayloadDumperViewModel
) {
    val toolsNavController = rememberNavController()
    val scope = rememberCoroutineScope()
    var backend by remember(systemManager) { mutableStateOf(systemManager.detectBackend()) }
    val refreshBackend: () -> Unit = {
        scope.launch {
            backend = systemManager.detectBackendWithHelper(probeRootIfNeeded = true)
        }
    }
    val openModuleControl: () -> Unit = {
        toolsNavController.navigate("module") {
            popUpTo("tools_main") { inclusive = false }
            launchSingleTop = true
        }
    }

    LaunchedEffect(systemManager, settingsManager.isFallbackEnabled) {
        backend = systemManager.detectBackendWithHelper(probeRootIfNeeded = settingsManager.isFallbackEnabled)
    }

    fun navigateBackToToolsMain() {
        toolsNavController.popBackStack()
    }

    val subEnter = fadeIn(tween(280)) + slideInHorizontally(tween(280)) { it }
    val subExitForward = fadeOut(tween(260)) + slideOutHorizontally(tween(260)) { -it / 4 }

    NavHost(
        navController = toolsNavController,
        startDestination = "tools_main",
        modifier = Modifier.fillMaxSize(),
        enterTransition = { subEnter },
        exitTransition = { subExitForward },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { ExitTransition.None },
    ) {
        composable(
            route = "tools_main",
            enterTransition = { EnterTransition.None },
            exitTransition = { subExitForward },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = { ExitTransition.None },
        ) {
            val style = LocalUiStyle.current
            val keyboxVm: KeyboxStatusViewModel = viewModel()
            val navigate: (String) -> Unit = { route ->
                toolsNavController.navigate(route) {
                    popUpTo("tools_main") { inclusive = false }
                    launchSingleTop = true
                }
            }
            if (isGlassStyle(style)) {
                ToolsGridScreen(
                    systemManager = systemManager,
                    onNavigate = navigate,
                    keyboxStatus = keyboxVm.state,
                    onRefreshStatus = { keyboxVm.refresh() }
                )
            } else {
                ToolsScreen(
                    onNavigate = navigate,
                    keyboxStatus = keyboxVm.state,
                    onRefreshStatus = { keyboxVm.refresh() }
                )
            }
        }
        composable("integrity") {
            BackendToolRoute(backend, "integrity", refreshBackend, ::navigateBackToToolsMain, openModuleControl) {
                PlayIntegrityToolScreen(systemManager = systemManager) { navigateBackToToolsMain() }
            }
        }
        composable("features") {
            BackendToolRoute(backend, "features", refreshBackend, ::navigateBackToToolsMain, openModuleControl) {
                FeaturesToolScreen(
                    systemManager = systemManager,
                    fallbackEnabled = settingsManager.isFallbackEnabled
                ) { navigateBackToToolsMain() }
            }
        }
        composable("spoofing") {
            BackendToolRoute(backend, "spoofing", refreshBackend, ::navigateBackToToolsMain, openModuleControl) {
                SpoofingToolScreen(systemManager = systemManager) { navigateBackToToolsMain() }
            }
        }
        composable("payload") {
            PayloadDumperScreen(
                viewModel = payloadDumperViewModel,
                onBack = { navigateBackToToolsMain() }
            )
        }
        // TODO: Restore PerfOverlayToolScreen
        /*
        composable("perf_overlay") {
            PerfOverlayToolScreen(
                systemManager = systemManager,
                onBack = { navigateBackToToolsMain() }
            )
        }
        */
        composable("hides") {
            BackendToolRoute(backend, "hides", refreshBackend, ::navigateBackToToolsMain, openModuleControl) {
                HideFeaturesToolScreen(
                    systemManager = systemManager,
                    onBack = { navigateBackToToolsMain() }
                )
            }
        }
        composable("diagnostics") {
            DebugDiagnosticsScreen(
                systemManager = systemManager,
                onBack = { navigateBackToToolsMain() }
            )
        }
        composable("module") {
            ModuleControlScreen(
                systemManager = systemManager,
                onBack = { navigateBackToToolsMain() },
                onBackendChanged = refreshBackend
            )
        }
        composable("module_control") {
            ModuleControlScreen(
                systemManager = systemManager,
                onBack = { navigateBackToToolsMain() },
                onBackendChanged = refreshBackend
            )
        }
        composable("kernel_manager") {
            KernelManagerScreen(
                systemManager = systemManager,
                onBack = { navigateBackToToolsMain() }
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ToolSubScreen(title: String, onBack: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    Scaffold(
        containerColor = appScaffoldContainerColor(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            haptic()
                            onBack()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                expandedHeight = 52.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = appTopBarContainerColor()
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.content_under_development, title),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
