package com.kousei.kaorios.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

@Composable
fun KaoriosAppLayout(
    destinations: List<NavigationDestination>, selectedIndex: Int,
    onSelect: (Int) -> Unit, title: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    val currentContent by rememberUpdatedState(content)
    val body = remember { movableContentOf { currentContent() } }
    val configuration = LocalConfiguration.current
    val useRail = configuration.screenWidthDp >= 600 || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    KaoriosScaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        topBar = { KaoriosTopBar(title, actions = actions, systemInsets = true) },
        bottomBar = { if (!useRail) KaoriosBottomNavigation(destinations, selectedIndex, onSelect) }
    ) { padding ->
        Row(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            if (useRail) KaoriosNavigationRail(destinations, selectedIndex, onSelect)
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) { body() }
            }
        }
    }
}
