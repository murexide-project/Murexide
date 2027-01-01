package com.juhao.murexide.ui.chatsearch
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.AppSearchBar
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.icons.AppIcons
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal fun formatSearchTimeLabel(
    preset: SearchTimePreset,
    customStartMillis: Long?,
    customEndMillis: Long?
): String {
    if (preset != SearchTimePreset.CUSTOM) {
        return if (preset == SearchTimePreset.ANY) "时间范围" else preset.label
    }
    if (customStartMillis == null && customEndMillis == null) {
        return SearchTimePreset.CUSTOM.label
    }
    val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())
    val startStr = customStartMillis?.let { fmt.format(Date(it)) }
    val endStr = customEndMillis?.let { fmt.format(Date(it)) }
    return when {
        startStr != null && endStr != null -> if (startStr == endStr) startStr else "$startStr - $endStr"
        startStr != null -> "$startStr 起"
        endStr != null -> "至 $endStr"
        else -> SearchTimePreset.CUSTOM.label
    }
}

private fun localMillisToUtcMidnight(localMillis: Long?): Long? {
    if (localMillis == null || localMillis <= 0L) return null
    val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            0
        )
        set(Calendar.MILLISECOND, 0)
    }
    return utcCal.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeRangeFilterSheet(
    currentPreset: SearchTimePreset,
    customStartMillis: Long?,
    customEndMillis: Long?,
    onSelectPreset: (SearchTimePreset) -> Unit,
    onOpenCustomPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "按时间范围筛选",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (currentPreset != SearchTimePreset.ANY) {
                    TextButton(
                        onClick = {
                            onSelectPreset(SearchTimePreset.ANY)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("time_filter_reset_button")
                    ) {
                        Text("清除")
                    }
                }
            }

            val presets = listOf(
                Triple(SearchTimePreset.ANY, AppIcons.History, "检索会话中的全部时间记录"),
                Triple(SearchTimePreset.TODAY, AppIcons.CalendarToday, "仅显示今天零点之后的消息"),
                Triple(SearchTimePreset.LAST_7_DAYS, AppIcons.DateRange, "最近 7 天内发送的消息"),
                Triple(SearchTimePreset.LAST_30_DAYS, AppIcons.CalendarMonth, "最近 30 天内发送的消息"),
                Triple(SearchTimePreset.LAST_180_DAYS, AppIcons.AccessTime, "最近 180 天内发送的消息")
            )

            presets.forEach { (preset, icon, subtitle) ->
                val selected = currentPreset == preset
                TimeOptionRow(
                    icon = icon,
                    title = preset.label,
                    subtitle = subtitle,
                    selected = selected,
                    testTag = "time_preset_${preset.name.lowercase(Locale.ROOT)}",
                    onClick = {
                        onSelectPreset(preset)
                        onDismiss()
                    }
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            val customSelected = currentPreset == SearchTimePreset.CUSTOM
            val customSubtitle = if (customSelected && (customStartMillis != null || customEndMillis != null)) {
                "当前已选：${formatSearchTimeLabel(SearchTimePreset.CUSTOM, customStartMillis, customEndMillis)}"
            } else {
                "指定起始日期与结束日期"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onOpenCustomPicker()
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("time_preset_custom"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (customSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Event,
                        contentDescription = null,
                        tint = if (customSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自定义日期范围…",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (customSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (customSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = customSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (customSelected) AppIcons.Check else AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (customSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TimeOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomDateRangePickerDialog(
    initialStartLocalMillis: Long?,
    initialEndLocalMillis: Long?,
    onConfirmUtcRange: (startUtcMillis: Long?, endUtcMillis: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val maxSelectableUtc = remember {
        localMillisToUtcMidnight(System.currentTimeMillis())?.plus(86_400_000L)
            ?: (System.currentTimeMillis() + 86_400_000L)
    }

    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = localMillisToUtcMidnight(initialStartLocalMillis),
        initialSelectedEndDateMillis = localMillisToUtcMidnight(initialEndLocalMillis),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                return utcTimeMillis <= maxSelectableUtc
            }
        }
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val start = pickerState.selectedStartDateMillis
                    val end = pickerState.selectedEndDateMillis ?: start
                    onConfirmUtcRange(start, end)
                    onDismiss()
                },
                enabled = pickerState.selectedStartDateMillis != null,
                modifier = Modifier.testTag("custom_date_range_confirm_button")
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("custom_date_range_cancel_button")
            ) {
                Text("取消")
            }
        }
    ) {
        DateRangePicker(
            state = pickerState,
            title = {
                Text(
                    text = "选择搜索日期范围",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            },
            showModeToggle = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(460.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SenderFilterBottomSheet(
    isGroupChat: Boolean,
    senders: List<SearchSenderOption>,
    selectedSenders: List<SearchSenderOption>,
    isLoadingSenders: Boolean,
    onSearchGroupMembers: (String) -> Unit,
    onToggleSender: (SearchSenderOption) -> Unit,
    onClearSenders: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var searchQuery by remember { mutableStateOf("") }

    val selectedIds = remember(selectedSenders) {
        selectedSenders.mapTo(HashSet()) { it.userId }
    }

    val filteredSenders = remember(senders, searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            senders
        } else {
            senders.filter { sender ->
                sender.name.contains(trimmed, ignoreCase = true) ||
                    sender.userId.contains(trimmed, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            selectedSenders.isEmpty() ->
                                if (isGroupChat) "选择群成员筛选（支持多选）" else "选择发送用户筛选"
                            isGroupChat ->
                                "选择群成员筛选（已选 ${selectedSenders.size} 人）"
                            else ->
                                "选择发送用户筛选（已选 ${selectedSenders.size} 人）"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (selectedSenders.isNotEmpty()) {
                    TextButton(
                        onClick = onClearSenders,
                        modifier = Modifier.testTag("sender_filter_reset_button")
                    ) {
                        Text("清除")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("sender_filter_done_button")
                ) {
                    Text("完成")
                }
            }

            AppSearchBar(
                query = searchQuery,
                onQueryChange = { newQuery ->
                    searchQuery = newQuery
                    if (isGroupChat && newQuery.isNotBlank()) {
                        onSearchGroupMembers(newQuery)
                    }
                },
                placeholder = if (isGroupChat) "搜索群成员昵称或用户 ID…" else "搜索发送人昵称或用户 ID…",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("sender_filter_search_bar")
            )

            AnimatedVisibility(
                visible = selectedSenders.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    selectedSenders.forEach { sender ->
                        InputChip(
                            selected = true,
                            onClick = { onToggleSender(sender) },
                            label = {
                                Text(
                                    text = sender.name.ifBlank { sender.userId },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                            },
                            avatar = {
                                if (sender.avatarUrl.isNotBlank()) {
                                    Avatar(
                                        url = sender.avatarUrl,
                                        size = 20.dp,
                                        alwaysCircle = true
                                    )
                                } else {
                                    Icon(
                                        imageVector = AppIcons.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = "移除 ${sender.name.ifBlank { sender.userId }}",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("selected_sender_chip_${sender.userId}")
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize()
            ) {
                if (searchQuery.isBlank()) {
                    item(key = "__all_senders__") {
                        val allSelected = selectedSenders.isEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable {
                                    onClearSenders()
                                    onDismiss()
                                }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("search_sender_option_all"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (allSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isGroupChat) AppIcons.Group else AppIcons.Person,
                                    contentDescription = null,
                                    tint = if (allSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "全部发送人",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (allSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = "不限制消息发送者",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (allSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "已选中",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    }
                }

                if (filteredSenders.isEmpty() && !isLoadingSenders) {
                    item(key = "__empty_senders__") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "未找到匹配「$searchQuery」的用户"
                                } else {
                                    "暂无可选发送人，输入关键词检索后将自动补全历史发送人"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filteredSenders, key = { it.userId }) { sender ->
                        val isSelected = sender.userId in selectedIds
                        val rowBg by animateColorAsState(
                            targetValue = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                            },
                            label = "sender_row_bg"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .background(rowBg)
                                .clickable { onToggleSender(sender) }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("search_sender_option_${sender.userId}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (sender.avatarUrl.isNotBlank()) {
                                Avatar(url = sender.avatarUrl, size = 40.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = sender.name.take(1).uppercase(Locale.ROOT).ifBlank { "?" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = sender.name.ifBlank { sender.userId },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    sender.roleLabel?.let { role ->
                                        SenderRoleBadge(role)
                                    }
                                }
                                Text(
                                    text = "ID: ${sender.userId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Icon(
                                imageVector = if (isSelected) AppIcons.CheckBox else AppIcons.CheckBoxOutlineBlank,
                                contentDescription = if (isSelected) "已选中" else "未选中",
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                if (isLoadingSenders) {
                    item(key = "__loading_senders__") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator(Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SenderRoleBadge(label: String) {
    val isSelf = label == "我"
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isSelf) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelf) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
