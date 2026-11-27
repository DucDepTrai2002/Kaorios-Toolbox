@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.kousei.kaorios.ui.components

import com.kousei.kaorios.ui.theme.KaoriosTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset

@Immutable
data class NavigationDestination(val label: String, val icon: ImageVector)

@Composable
fun ExpressiveBottomNavigation(
    destinations: List<NavigationDestination>, selectedIndex: Int,
    onSelect: (Int) -> Unit, modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val isDark = isSystemInDarkTheme()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 40.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val count = destinations.size.coerceAtLeast(1)
        val horizontalPadding = 8.dp
        val spacing = 8.dp
        val maxAvailableWidth = (maxWidth - 32.dp).coerceAtLeast(180.dp)
        val itemWidth = ((maxAvailableWidth - (horizontalPadding * 2) - (spacing * (count - 1))) / count)
            .coerceIn(56.dp, 90.dp)
        val itemHeight = 44.dp

        val barShape = RoundedCornerShape(22.dp)
        val itemShape = RoundedCornerShape(16.dp)

        val indicatorOffset by animateDpAsState(
            targetValue = (itemWidth + spacing) * selectedIndex,
            animationSpec = KaoriosTheme.motionScheme.defaultSpatialSpec(),
            label = "destination indicator"
        )

        val dockBg = if (isDark) Color(0xDD1E1E22) else Color(0xEEF7F7FA)

        val glassBorder = BorderStroke(
            width = 1.5.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF22D3EE),  // Cyan
                    Color(0xFF4FD1C5),  // Teal
                    Color(0xFF818CF8),  // Indigo
                    Color(0xFFC084FC)   // Purple
                )
            )
        )

        val indicatorBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF22D3EE).copy(alpha = 0.3f),  // Cyan
                Color(0xFF4FD1C5).copy(alpha = 0.3f),  // Teal
                Color(0xFF818CF8).copy(alpha = 0.25f), // Indigo
                Color(0xFFC084FC).copy(alpha = 0.25f)  // Purple
            )
        )

        Surface(
            modifier = Modifier.shadow(
                elevation = 16.dp,
                shape = barShape,
                spotColor = Color.Black.copy(alpha = if (isDark) 0.5f else 0.15f),
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.35f else 0.10f)
            ),
            shape = barShape,
            color = dockBg,
            border = glassBorder,
            tonalElevation = 0.dp
        ) {
            Box(Modifier.padding(horizontal = horizontalPadding, vertical = 6.dp)) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(with(density) { indicatorOffset.roundToPx() }, 0) }
                        .width(itemWidth)
                        .height(itemHeight)
                        .clip(itemShape)
                        .background(indicatorBrush)
                        .testTag("expressive indicator")
                )

                Row(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    destinations.forEachIndexed { index, destination ->
                        ExpressiveNavigationItem(
                            destination = destination,
                            selected = selectedIndex == index,
                            width = itemWidth,
                            height = itemHeight,
                            isDark = isDark,
                            onClick = { onSelect(index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveNavigationItem(
    destination: NavigationDestination,
    selected: Boolean,
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val selectedColor = Color(0xFF22D3EE)
    val unselectedColor = if (isDark) Color.White.copy(alpha = 0.7f) else Color(0xFF64748B)

    val tint by animateColorAsState(
        targetValue = if (selected) selectedColor else unselectedColor,
        animationSpec = KaoriosTheme.motionScheme.defaultEffectsSpec(),
        label = "destination tint"
    )

    Column(
        modifier = Modifier
            .testTag("destination ${destination.label}")
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = destination.label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = destination.label,
            color = tint,
            style = KaoriosTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KaoriosBottomNavigation(destinations: List<NavigationDestination>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    ExpressiveBottomNavigation(destinations, selectedIndex, onSelect)
}

@Composable
fun KaoriosNavigationRail(destinations: List<NavigationDestination>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    NavigationRail(containerColor = KaoriosTheme.colorScheme.background) {
        Spacer(Modifier.weight(1f))
        destinations.forEachIndexed { index, destination ->
            NavigationRailItem(
                selected = selectedIndex == index, onClick = { onSelect(index) },
                icon = { Icon(destination.icon, null) }, label = { Text(destination.label) }
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
