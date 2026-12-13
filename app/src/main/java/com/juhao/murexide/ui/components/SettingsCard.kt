package com.juhao.murexide.ui.components

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

fun settingsItemShape(isTop: Boolean, isBottom: Boolean): Shape {
    val cornerRadius = 24.dp
    val smallRadius = 4.dp
    return when {
        isTop && isBottom -> RoundedCornerShape(cornerRadius)
        isTop -> RoundedCornerShape(
            topStart = cornerRadius,
            topEnd = cornerRadius,
            bottomStart = smallRadius,
            bottomEnd = smallRadius
        )
        isBottom -> RoundedCornerShape(
            topStart = smallRadius,
            topEnd = smallRadius,
            bottomStart = cornerRadius,
            bottomEnd = cornerRadius
        )
        else -> RoundedCornerShape(smallRadius)
    }
}

@Composable
fun SettingsGroupHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 32.dp, top = 16.dp, bottom = 8.dp)
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsGroupSurface(
    isTop: Boolean = false,
    isBottom: Boolean = false,
    id: String? = null,
    highlightId: String? = null,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val shape = settingsItemShape(isTop, isBottom)
    val isTarget = id != null && id == highlightId
    var visible by remember(isTarget) { mutableStateOf(isTarget) }

    LaunchedEffect(isTarget) {
        if (isTarget) {
            visible = true
            delay(1800)
            visible = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(400),
        label = "settings_highlight_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
    ) {
        SegmentedListItem(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            verticalAlignment = Alignment.CenterVertically,
            shapes = ListItemShapes(
                shape = shape,
                pressedShape = shape,
                focusedShape = shape,
                hoveredShape = shape,
                draggedShape = shape,
                selectedShape = shape
            ),
            colors = ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            contentPadding = contentPadding,
            content = content
        )
        if (alpha > 0.01f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = alpha }
                    .clip(shape)
                    .background(Color(0x33FFC107))
            )
        }
    }
}

@Composable
fun SettingsItem(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    isEnabled: Boolean = true,
    isDestructive: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
    endIcon: ImageVector? = AppIcons.NavigateNext,
    isTop: Boolean = false,
    isBottom: Boolean = false,
    id: String? = null,
    highlightId: String? = null,
    selectedText: String? = null,
    onClick: () -> Unit = {}
) {
    SettingsGroupSurface(
        isTop = isTop,
        isBottom = isBottom,
        id = id,
        highlightId = highlightId,
        enabled = isEnabled,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        leadingContent = icon?.let { image ->
            { Icon(imageVector = image, contentDescription = null, modifier = Modifier.size(24.dp)) }
        },
        supportingContent = if (subtitle != null || selectedText != null) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    subtitle?.let { Text(text = it, style = MaterialTheme.typography.bodySmall) }
                    selectedText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = if (isEnabled) 1f else 0.38f)
                        )
                    }
                }
            }
        } else null,
        trailingContent = if (trailingContent != null || endIcon != null) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    trailingContent?.invoke()
                    if (trailingContent != null && endIcon != null) Spacer(Modifier.width(4.dp))
                    endIcon?.let { image ->
                        AutoMirroredIcon(
                            image,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = LocalContentColor.current.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        } else null
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isDestructive) {
                MaterialTheme.colorScheme.error.copy(alpha = if (isEnabled) 1f else 0.38f)
            } else LocalContentColor.current
        )
    }
}

@Composable
fun SettingsSwitchItem(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isEnabled: Boolean = true,
    isDestructive: Boolean = false,
    isTop: Boolean = false,
    isBottom: Boolean = false,
    id: String? = null,
    highlightId: String? = null
) {
    SettingsItem(
        endIcon = null,
        icon = icon,
        title = title,
        subtitle = subtitle,
        isEnabled = isEnabled,
        isDestructive = isDestructive,
        isTop = isTop,
        isBottom = isBottom,
        id = id,
        highlightId = highlightId,
        onClick = { onCheckedChange(!checked) },
        trailingContent = {
            StyledSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = isEnabled
            )
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsDropdownItem(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onOptionSelected: (String) -> Unit,
    isEnabled: Boolean = true,
    isTop: Boolean = false,
    isBottom: Boolean = false,
    id: String? = null,
    highlightId: String? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selectedValue }?.second ?: selectedValue

    SettingsItem(
        endIcon = null,
        icon = icon,
        title = title,
        subtitle = subtitle,
        isEnabled = isEnabled,
        isDestructive = false,
        isTop = isTop,
        isBottom = isBottom,
        id = id,
        highlightId = highlightId,
        selectedText = selectedLabel,
        onClick = { expanded = true },
        trailingContent = {
            Box {
                Icon(
                    imageVector = AppIcons.KeyboardArrowDown,
                    contentDescription = "选择",
                    modifier = Modifier.size(20.dp)
                )
                ExpressiveDropdownMenu(
                    expanded = expanded && isEnabled,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEachIndexed { index, (value, label) ->
                        CheckableDropdownMenuItem(
                            checked = selectedValue == value,
                            onCheckedChange = {
                                onOptionSelected(value)
                                expanded = false
                            },
                            text = { Text(label) },
                            shapes = MenuDefaults.itemShape(index, options.size),
                            checkedLeadingIcon = {
                                Icon(
                                    AppIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize)
                                )
                            }
                        )
                    }
                }
            }
        }
    )
}

@Composable
fun CustomItemCell(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    isEnabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val alpha = if (isEnabled) 1f else 0.38f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha)
            .then(
                if (onClick != null && isEnabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}