@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kousei.kaorios.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.DialogProperties
import com.kousei.kaorios.ui.theme.*

@Composable
fun KaoriosCard(
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit
) = KaoriosShapedCard(modifier, androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius), content)

@Composable
fun KaoriosShapedCard(
    modifier: Modifier = Modifier,
    shape: Shape = KaoriosTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit
) {
    val alpha = (1f - LocalCardDimAmount.current * 0.88f).coerceIn(0.12f, 1f)
    val color = appCardContainerColor().copy(alpha = alpha)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = color),
        content = content
    )
}

@Composable
fun KaoriosScaffold(
    modifier: Modifier = Modifier,
    containerColor: Color = appScaffoldContainerColor(),
    contentWindowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    val currentContent by rememberUpdatedState(content)
    val body = remember { movableContentOf<PaddingValues> { padding -> currentContent(padding) } }
    Scaffold(
        modifier = modifier, containerColor = containerColor, contentWindowInsets = contentWindowInsets,
        topBar = topBar, bottomBar = bottomBar, snackbarHost = snackbarHost, content = body
    )
}

@Composable
fun KaoriosTopBar(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    systemInsets: Boolean = false
) {
    TopAppBar(
        title = { Text(title, style = KaoriosTheme.typography.titleLarge) },
        navigationIcon = navigationIcon, actions = actions,
        windowInsets = if (systemInsets) TopAppBarDefaults.windowInsets else WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = appTopBarContainerColor())
    )
}

@Composable
fun KaoriosListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
) {
    ListItem(
        headlineContent = headlineContent, modifier = modifier.heightIn(min = 64.dp),
        supportingContent = supportingContent, leadingContent = leadingContent,
        trailingContent = trailingContent, colors = colors
    )
}

@Composable
fun KaoriosButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    colors: ButtonColors = ButtonDefaults.buttonColors(
        containerColor = KaoriosTheme.colorScheme.primary,
        contentColor = KaoriosTheme.colorScheme.onPrimary,
        disabledContainerColor = KaoriosTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        disabledContentColor = KaoriosTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    ),
    content: @Composable RowScope.() -> Unit
) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, shape = shape, colors = colors, contentPadding = contentPadding, content = content)
}

@Composable
fun KaoriosOutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = contentPadding, content = content)
}

@Composable
fun KaoriosTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = contentPadding, content = content)
}

@Composable
fun KaoriosSwitch(
    checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier, enabled: Boolean = true, label: String? = null
) {
    val describedModifier = if (label == null) modifier else modifier.semantics { contentDescription = label }
    Switch(checked, onCheckedChange, describedModifier, enabled = enabled)
}

@Composable
fun KaoriosSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, enabled: Boolean = true
) {
    Slider(value, onValueChange, modifier, enabled, valueRange = valueRange)
}

@Composable
fun KaoriosDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier, dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    scrollableText: Boolean = true
) {
    AlertDialog(
        onDismissRequest = onDismissRequest, confirmButton = confirmButton, modifier = modifier,
        dismissButton = dismissButton, icon = icon, title = title,
        // Use a ColumnScope receiver for the text slot so callers can safely use
        // Modifier.weight(). In a plain Box weight has no scope and resolves to an
        // unconstrained intrinsic measurement loop under Robolectric/espresso.
        // The Box wraps the column so the optional vertical scroll still applies.
        text = text?.let { body ->
            {
                Box(if (scrollableText) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
                    Column { body() }
                }
            }
        },
        shape = KaoriosTheme.shapes.extraLarge, properties = properties
    )
}

@Composable
fun KaoriosIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    IconButton(onClick, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).then(modifier), enabled, content = content)
}

@Composable
fun KaoriosProgressIndicator(
    modifier: Modifier = Modifier, color: Color = KaoriosTheme.colorScheme.primary,
    strokeWidth: androidx.compose.ui.unit.Dp = 4.dp, progress: (() -> Float)? = null
) {
    if (progress == null) CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = strokeWidth)
    else CircularProgressIndicator(progress = progress, modifier = modifier, color = color, strokeWidth = strokeWidth)
}

@Composable
fun KaoriosTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = KaoriosTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1, shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors()
) {
    OutlinedTextField(
        value, onValueChange, modifier, enabled, readOnly, textStyle, label, placeholder,
        leadingIcon, trailingIcon, supportingText = supportingText, isError = isError,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, minLines = minLines, shape = shape, colors = colors
    )
}

@Composable
fun KaoriosCheckbox(
    checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true, colors: CheckboxColors = CheckboxDefaults.colors(), label: String? = null
) {
    val describedModifier = if (label == null) modifier else modifier.semantics { contentDescription = label }
    Checkbox(checked, onCheckedChange, describedModifier, enabled, colors = colors)
}

@Composable
fun KaoriosChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FilterChip(selected, onClick, label, modifier, enabled)
}

@Composable
fun KaoriosTextField(
    value: androidx.compose.ui.text.input.TextFieldValue,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: androidx.compose.ui.text.TextStyle = KaoriosTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null, singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value, onValueChange, modifier, textStyle = textStyle, label = label,
        singleLine = singleLine, maxLines = maxLines, trailingIcon = trailingIcon
    )
}

@Composable
fun KaoriosActionMenu(
    expanded: Boolean,
    labels: List<String>,
    onDismissRequest: () -> Unit,
    onSelect: (Int) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        labels.forEachIndexed { index, label ->
            DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(index) })
        }
    }
}

@Composable
fun KaoriosTextButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding
) {
    TextButton(onClick, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).then(modifier), enabled, contentPadding = contentPadding) { Text(text) }
}

@Composable
fun KaoriosDivider(modifier: Modifier = Modifier, thickness: androidx.compose.ui.unit.Dp = 1.dp, color: Color = KaoriosTheme.colorScheme.outlineVariant) {
    HorizontalDivider(modifier, thickness, color)
}

@Composable
fun KaoriosRadioButton(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val target = if (onClick == null) modifier else Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).then(modifier)
    RadioButton(selected, onClick, target, enabled)
}

@Composable
fun KaoriosSurface(modifier: Modifier = Modifier, shape: Shape = KaoriosTheme.shapes.medium, color: Color = KaoriosTheme.colorScheme.surface, contentColor: Color = KaoriosTheme.colorScheme.onSurface, content: @Composable () -> Unit) {
    Surface(modifier = modifier, shape = shape, color = color, contentColor = contentColor, content = content)
}

@Composable
fun KaoriosTabs(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selectedIndex) {
        labels.forEachIndexed { index, label ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                modifier = Modifier.height(48.dp),
                text = { Text(label) }
            )
        }
    }
}

@Composable
fun KaoriosRadioOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KaoriosRadioButton(selected, onClick = null)
        Text(label, Modifier.weight(1f), style = KaoriosTheme.typography.bodySmall)
    }
}
