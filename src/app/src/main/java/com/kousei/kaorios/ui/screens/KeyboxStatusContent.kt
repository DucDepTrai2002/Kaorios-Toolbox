package com.kousei.kaorios.ui.screens

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R

@Composable
internal fun KeyboxStatusSummary(
    state: KeyboxStatusState,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        when (state) {
            KeyboxStatusState.Loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KaoriosProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = KaoriosTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.downloading_data),
                        style = KaoriosTheme.typography.bodySmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            KeyboxStatusState.Error -> {
                Text(
                    text = stringResource(R.string.keybox_status_error),
                    style = KaoriosTheme.typography.bodySmall,
                    color = KaoriosTheme.colorScheme.error
                )
            }
            is KeyboxStatusState.Ready -> {
                val statusFormatted = state.value.status.replaceFirstChar { it.uppercase() }
                Text(
                    text = stringResource(R.string.keybox_status_value, statusFormatted),
                    style = KaoriosTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = KaoriosTheme.colorScheme.onSurface
                )
                state.value.totalValid?.let { count ->
                    Text(
                        text = stringResource(R.string.keybox_status_valid_count, count),
                        style = KaoriosTheme.typography.labelSmall,
                        color = KaoriosTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun KeyboxStatusContent(
    state: KeyboxStatusState,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.notifications),
            style = KaoriosTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = KaoriosTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        KeyboxStatusSummary(state = state)
    }
}
