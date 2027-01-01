package com.juhao.murexide.ui.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.BotMenuItem
import com.juhao.murexide.ui.components.ExpressiveDropdownMenu
import com.juhao.murexide.ui.icons.AppIcons

@Composable
fun BotQuickMenuBar(
    menus: List<BotMenuItem>,
    onMenuClick: (menu: BotMenuItem, selectedOption: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (menus.isEmpty()) return

    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("bot_quick_menu_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        menus.forEach { menu ->
            key(menu.id, menu.name) {
                BotQuickMenuCapsule(
                    menu = menu,
                    onMenuClick = onMenuClick
                )
            }
        }
    }
}

@Composable
private fun BotQuickMenuCapsule(
    menu: BotMenuItem,
    onMenuClick: (menu: BotMenuItem, selectedOption: String?) -> Unit
) {
    var dropdownExpanded by remember { mutableStateOf(false) }
    val isActive = menu.menuType == BotMenuItem.TYPE_TOGGLE && menu.isToggled

    val containerColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bot_menu_bg"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bot_menu_fg"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bot_menu_border"
    )

    Box {
        Surface(
            onClick = {
                if (menu.menuType == BotMenuItem.TYPE_DROPDOWN) {
                    dropdownExpanded = true
                } else {
                    onMenuClick(menu, null)
                }
            },
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.testTag("bot_quick_menu_item_${menu.id}")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (menu.menuType) {
                    BotMenuItem.TYPE_TOGGLE -> {
                        Icon(
                            imageVector = if (isActive) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                            contentDescription = if (isActive) "已开启" else "未开启",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    BotMenuItem.TYPE_NORMAL -> {
                        if (menu.menuAction == BotMenuItem.ACTION_JUMP) {
                            Icon(
                                imageVector = AppIcons.Link,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                val displayLabel = if (menu.menuType == BotMenuItem.TYPE_DROPDOWN && menu.select.isNotBlank()) {
                    "${menu.name}: ${menu.select}"
                } else {
                    menu.name
                }

                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (menu.menuType == BotMenuItem.TYPE_DROPDOWN) {
                    Icon(
                        imageVector = if (dropdownExpanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                        contentDescription = "展开选项",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (menu.menuType == BotMenuItem.TYPE_DROPDOWN) {
            val options = remember(menu.content) { menu.dropdownOptions() }
            ExpressiveDropdownMenu(
                expanded = dropdownExpanded,
                onDismissRequest = { dropdownExpanded = false }
            ) {
                if (options.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("暂无可选项目") },
                        onClick = { dropdownExpanded = false },
                        enabled = false
                    )
                } else {
                    options.forEach { option ->
                        val isOptionSelected = option == menu.select
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    fontWeight = if (isOptionSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (isOptionSelected) {
                                {
                                    Icon(
                                        AppIcons.Check,
                                        contentDescription = "当前选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                dropdownExpanded = false
                                onMenuClick(menu, option)
                            }
                        )
                    }
                }
            }
        }
    }
}
