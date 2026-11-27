package com.kousei.kaorios.ui.components

import com.kousei.kaorios.ui.theme.KaoriosTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun DeviceHeroCard(
    name: String, subtitle: String,
    onHeroClick: () -> Unit, onNameClick: () -> Unit, onSubtitleClick: () -> Unit,
    background: @Composable BoxScope.() -> Unit,
    avatar: @Composable () -> Unit
) {
    KaoriosCard {
        Box(Modifier.fillMaxWidth().heightIn(min = 240.dp).clickable(onClick = onHeroClick)) {
            background()
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.2f), Color.Black.copy(alpha = 0.65f)))))
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                avatar()
                Text(name, Modifier.clickable(onClick = onNameClick).padding(8.dp),
                    style = KaoriosTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text(subtitle, Modifier.clickable(onClick = onSubtitleClick).padding(8.dp),
                    style = KaoriosTheme.typography.bodyMedium, color = Color.White)
            }
        }
    }
}
