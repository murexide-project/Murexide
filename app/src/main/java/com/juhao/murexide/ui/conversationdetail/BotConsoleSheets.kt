package com.juhao.murexide.ui.conversationdetail
import com.juhao.murexide.ui.components.AppOutlinedTextField

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.BotMenuItem
import com.juhao.murexide.data.InstructionItem
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.EmptyPlaceholder
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotInstructionManageSheet(
    instructions: List<InstructionItem>,
    isLoading: Boolean,
    isSubmitting: Boolean,
    sortDirty: Boolean,
    onDismiss: () -> Unit,
    onMoveInstruction: (fromIndex: Int, toIndex: Int) -> Unit,
    onSaveSort: () -> Unit,
    onSaveInstruction: (
        editingId: Long?,
        name: String,
        desc: String,
        type: Int,
        hintText: String,
        defaultText: String,
        formJson: String
    ) -> Unit,
    onDeleteInstruction: (InstructionItem) -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var editingTarget by remember { mutableStateOf<InstructionItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteConfirmTarget by remember { mutableStateOf<InstructionItem?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "指令管理",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "创建、编辑或调整机器人的斜杠指令顺序",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (sortDirty) {
                    FilledTonalButton(
                        onClick = onSaveSort,
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("save_instruction_sort_button")
                    ) {
                        Text("保存排序")
                    }
                }
                Button(
                    onClick = {
                        editingTarget = null
                        showEditor = true
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier.testTag("add_instruction_button")
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增")
                }
            }

            Spacer(Modifier.height(16.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                }
                instructions.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyPlaceholder(
                            icon = AppIcons.Code,
                            title = "暂未配置机器人指令"
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = instructions,
                            key = { _, item -> item.id }
                        ) { index, item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 1.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "/${item.name}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            AssistChip(
                                                onClick = {
                                                    editingTarget = item
                                                    showEditor = true
                                                },
                                                label = {
                                                    Text(
                                                        text = when (item.type) {
                                                            2 -> "直发"
                                                            5 -> "表单"
                                                            else -> "普通"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                        }
                                        if (item.desc.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { onMoveInstruction(index, index - 1) },
                                        enabled = index > 0 && !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.KeyboardArrowUp,
                                            contentDescription = "上移指令",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveInstruction(index, index + 1) },
                                        enabled = index < instructions.lastIndex && !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.KeyboardArrowDown,
                                            contentDescription = "下移指令",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editingTarget = item
                                            showEditor = true
                                        },
                                        enabled = !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.Edit,
                                            contentDescription = "编辑指令",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { deleteConfirmTarget = item },
                                        enabled = !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.Delete,
                                            contentDescription = "删除指令",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        BotInstructionEditorDialog(
            initial = editingTarget,
            isSubmitting = isSubmitting,
            onDismiss = { showEditor = false },
            onConfirm = { name, desc, type, hintText, defaultText, formJson ->
                onSaveInstruction(editingTarget?.id, name, desc, type, hintText, defaultText, formJson)
                showEditor = false
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("删除指令？") },
            text = { Text("确定删除指令「/${target.name}」吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteInstruction(target)
                        deleteConfirmTarget = null
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun BotInstructionEditorDialog(
    initial: InstructionItem?,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        desc: String,
        type: Int,
        hintText: String,
        defaultText: String,
        formJson: String
    ) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var desc by remember(initial) { mutableStateOf(initial?.desc.orEmpty()) }
    var type by remember(initial) { mutableIntStateOf(initial?.type ?: 1) }
    var hintText by remember(initial) { mutableStateOf(initial?.hintText.orEmpty()) }
    var defaultText by remember(initial) { mutableStateOf(initial?.defaultText.orEmpty()) }
    var formJson by remember(initial) { mutableStateOf(initial?.form?.ifBlank { "[]" } ?: "[]") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增指令" else "编辑指令") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppOutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text("指令名称") },
                    placeholder = { Text("例如：查询天气") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AppOutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("指令描述（选填）") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "指令类型",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == 1,
                        onClick = { type = 1 },
                        label = { Text("普通输入") }
                    )
                    FilterChip(
                        selected = type == 2,
                        onClick = { type = 2 },
                        label = { Text("点击直发") }
                    )
                    FilterChip(
                        selected = type == 5,
                        onClick = { type = 5 },
                        label = { Text("自定义表单") }
                    )
                }

                AnimatedContent(targetState = type, label = "instruction_type_fields") { currentType ->
                    when (currentType) {
                        1 -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppOutlinedTextField(
                                value = hintText,
                                onValueChange = { hintText = it },
                                label = { Text("输入框提示文字") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            AppOutlinedTextField(
                                value = defaultText,
                                onValueChange = { defaultText = it },
                                label = { Text("默认预填内容") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        5 -> AppOutlinedTextField(
                            value = formJson,
                            onValueChange = {
                                formJson = it
                                validationError = null
                            },
                            label = { Text("表单配置 JSON 数组") },
                            placeholder = { Text("[]") },
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                            minLines = 3,
                            maxLines = 7,
                            modifier = Modifier.fillMaxWidth()
                        )
                        else -> Spacer(Modifier.height(2.dp))
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val trimmedName = name.trim().removePrefix("/")
                    if (trimmedName.isBlank()) {
                        validationError = "指令名称不能为空"
                        return@Button
                    }
                    if (type == 5) {
                        val trimmedForm = formJson.trim()
                        val validJson = runCatching {
                            Json.parseToJsonElement(trimmedForm) is JsonArray
                        }.getOrDefault(false)
                        if (!validJson) {
                            validationError = "表单配置必须是有效的 JSON 数组（例如 []）"
                            return@Button
                        }
                    }
                    onConfirm(
                        trimmedName,
                        desc.trim(),
                        type,
                        if (type == 1) hintText.trim() else "",
                        if (type == 1) defaultText.trim() else "",
                        if (type == 5) formJson.trim() else ""
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotMenuManageSheet(
    menus: List<BotMenuItem>,
    isLoading: Boolean,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSaveMenu: (
        editingId: Long?,
        name: String,
        content: String,
        menuType: Int,
        menuAction: Int
    ) -> Unit,
    onDeleteMenu: (BotMenuItem) -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var editingTarget by remember { mutableStateOf<BotMenuItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteConfirmTarget by remember { mutableStateOf<BotMenuItem?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "底部快捷菜单",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "配置会话输入框上方的快捷按钮、开关与下拉菜单",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        editingTarget = null
                        showEditor = true
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier.testTag("add_bot_menu_button")
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("新增")
                }
            }

            Spacer(Modifier.height(16.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                }
                menus.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyPlaceholder(
                            icon = AppIcons.BottomBar,
                            title = "暂未配置底部快捷菜单"
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = menus,
                            key = { _, item -> if (item.id != 0L) item.id else item.name.hashCode() }
                        ) { _, item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 1.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            AssistChip(
                                                onClick = {
                                                    editingTarget = item
                                                    showEditor = true
                                                },
                                                label = {
                                                    Text(
                                                        text = when (item.menuType) {
                                                            BotMenuItem.TYPE_TOGGLE -> "开关按钮"
                                                            BotMenuItem.TYPE_DROPDOWN -> "下拉菜单"
                                                            else -> "普通按钮"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            )
                                        }
                                        if (item.content.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.content,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            editingTarget = item
                                            showEditor = true
                                        },
                                        enabled = !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.Edit,
                                            contentDescription = "编辑菜单",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { deleteConfirmTarget = item },
                                        enabled = !isSubmitting
                                    ) {
                                        Icon(
                                            AppIcons.Delete,
                                            contentDescription = "删除菜单",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        BotMenuEditorDialog(
            initial = editingTarget,
            isSubmitting = isSubmitting,
            onDismiss = { showEditor = false },
            onConfirm = { name, content, menuType, menuAction ->
                onSaveMenu(editingTarget?.id, name, content, menuType, menuAction)
                showEditor = false
            }
        )
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("删除快捷菜单？") },
            text = { Text("确定删除快捷菜单「${target.name}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteMenu(target)
                        deleteConfirmTarget = null
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun BotMenuEditorDialog(
    initial: BotMenuItem?,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        content: String,
        menuType: Int,
        menuAction: Int
    ) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var menuType by remember(initial) { mutableIntStateOf(initial?.menuType ?: BotMenuItem.TYPE_NORMAL) }
    var menuAction by remember(initial) { mutableIntStateOf(initial?.menuAction ?: BotMenuItem.ACTION_REPORT) }
    var content by remember(initial) { mutableStateOf(initial?.content.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增快捷菜单" else "编辑快捷菜单") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppOutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text("菜单标题") },
                    placeholder = { Text("例如：今日签到") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "菜单形态",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = menuType == BotMenuItem.TYPE_NORMAL,
                        onClick = { menuType = BotMenuItem.TYPE_NORMAL },
                        label = { Text("普通按钮") }
                    )
                    FilterChip(
                        selected = menuType == BotMenuItem.TYPE_TOGGLE,
                        onClick = {
                            menuType = BotMenuItem.TYPE_TOGGLE
                            menuAction = BotMenuItem.ACTION_REPORT
                        },
                        label = { Text("开关按钮") }
                    )
                    FilterChip(
                        selected = menuType == BotMenuItem.TYPE_DROPDOWN,
                        onClick = {
                            menuType = BotMenuItem.TYPE_DROPDOWN
                            menuAction = BotMenuItem.ACTION_REPORT
                        },
                        label = { Text("下拉选择") }
                    )
                }

                if (menuType == BotMenuItem.TYPE_NORMAL) {
                    Text(
                        text = "点击动作",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = menuAction == BotMenuItem.ACTION_REPORT,
                            onClick = { menuAction = BotMenuItem.ACTION_REPORT },
                            label = { Text("上报事件") }
                        )
                        FilterChip(
                            selected = menuAction == BotMenuItem.ACTION_JUMP,
                            onClick = { menuAction = BotMenuItem.ACTION_JUMP },
                            label = { Text("跳转网页") }
                        )
                        FilterChip(
                            selected = menuAction == BotMenuItem.ACTION_COPY,
                            onClick = { menuAction = BotMenuItem.ACTION_COPY },
                            label = { Text("复制文本") }
                        )
                    }
                }

                AppOutlinedTextField(
                    value = content,
                    onValueChange = {
                        content = it
                        validationError = null
                    },
                    label = {
                        Text(
                            when {
                                menuType == BotMenuItem.TYPE_DROPDOWN -> "下拉选项（用 # 分隔）"
                                menuAction == BotMenuItem.ACTION_JUMP -> "跳转 URL"
                                menuAction == BotMenuItem.ACTION_COPY -> "复制内容"
                                else -> "事件值 / 参数"
                            }
                        )
                    },
                    placeholder = {
                        Text(
                            when {
                                menuType == BotMenuItem.TYPE_DROPDOWN -> "选项一#选项二#选项三"
                                menuAction == BotMenuItem.ACTION_JUMP -> "https://..."
                                else -> "留空默认使用菜单标题"
                            }
                        )
                    },
                    minLines = if (menuType == BotMenuItem.TYPE_DROPDOWN) 2 else 1,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedContent = content.trim()
                    if (trimmedName.isBlank()) {
                        validationError = "菜单标题不能为空"
                        return@Button
                    }
                    if (menuType == BotMenuItem.TYPE_DROPDOWN && trimmedContent.isBlank()) {
                        validationError = "请填写至少一个下拉选项（使用 # 分隔）"
                        return@Button
                    }
                    if (menuType == BotMenuItem.TYPE_NORMAL &&
                        menuAction == BotMenuItem.ACTION_JUMP &&
                        !(trimmedContent.startsWith("http://") || trimmedContent.startsWith("https://"))
                    ) {
                        validationError = "跳转链接需以 http:// 或 https:// 开头"
                        return@Button
                    }
                    onConfirm(trimmedName, trimmedContent, menuType, menuAction)
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
