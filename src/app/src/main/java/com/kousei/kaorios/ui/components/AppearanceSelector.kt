package com.kousei.kaorios.ui.components

import com.kousei.kaorios.ui.theme.KaoriosTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kousei.kaorios.R
import com.kousei.kaorios.ui.haptics.rememberKaoriosHapticCallback
import com.kousei.kaorios.ui.theme.UiStyle

@Composable
fun KaoriosSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.padding(horizontal = 8.dp),
            style = KaoriosTheme.typography.titleMedium)
        KaoriosCard { content() }
    }
}

@Composable
fun AppearanceSelector(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val haptic = rememberKaoriosHapticCallback()
    KaoriosDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_group_appearance)) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(UiStyle.FLOATING, UiStyle.LIQUID_GLASS).forEach { style ->
                    val checked = UiStyle.resolve(selected) == style
                    KaoriosCard {
                        KaoriosListItem(
                            modifier = Modifier.selectable(checked, role = Role.RadioButton) {
                                haptic(); onSelect(style); onDismiss()
                            },
                            headlineContent = { Text(stringResource(when (style) {
                                UiStyle.LIQUID_GLASS -> R.string.ui_style_liquid_glass
                                else -> R.string.ui_style_floating
                            })) },
                            supportingContent = { Text(stringResource(when (style) {
                                UiStyle.LIQUID_GLASS -> R.string.ui_style_liquid_glass_desc
                                else -> R.string.ui_style_floating_desc
                            })) },
                            trailingContent = { KaoriosRadioButton(checked, onClick = null) }
                        )
                    }
                }
            }
        },
        confirmButton = { KaoriosTextButton(text = stringResource(R.string.close), onClick = onDismiss) }
    )
}
