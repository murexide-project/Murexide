package com.juhao.murexide.ui.conversationdetail

import android.content.ClipData
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotSettingsScreen(
    viewModel: BotSettingsViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit = onBack,
    onBotDeleted: () -> Unit = onBack
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val nameState = rememberSyncedTextFieldState(uiState.name, viewModel::updateName)
    val introductionState = rememberSyncedTextFieldState(uiState.introduction, viewModel::updateIntroduction)
    val linkState = rememberSyncedTextFieldState(uiState.link, viewModel::updateLink)
    val settingJsonState = rememberSyncedTextFieldState(uiState.settingJson, viewModel::updateSettingJson)

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.uploadAvatar(context, uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is BotSettingsViewModel.BotSettingsEvent.ShowToast ->
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                is BotSettingsViewModel.BotSettingsEvent.Saved -> onSaved()
                is BotSettingsViewModel.BotSettingsEvent.BotDeleted -> onBotDeleted()
            }
        }
    }

    StyledScaffold(
        title = { Text("机器人设置") },
        navigationIcon = {
            IconButton(onClick = onBack) {
                AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
            }
        },
        actions = {
            if (uiState.isSaving) {
                AppLoadingIndicator(
                    modifier = Modifier
                        .size(24.dp)
                        .padding(end = 4.dp),
                    strokeWidth = 2.dp
                )
            } else if (uiState.original != null) {
                IconButton(
                    onClick = { viewModel.save() },
                    enabled = !uiState.isUploadingAvatar
                ) {
                    Icon(AppIcons.Check, contentDescription = "保存")
                }
            }
        }
    ) { padding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) { AppLoadingIndicator() }
            return@StyledScaffold
        }

        val loadError = uiState.loadError
        if (loadError != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = loadError,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = viewModel::load) { Text("重试") }
            }
            return@StyledScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Avatar(
                        url = uiState.avatarUrl,
                        size = 88.dp,
                        modifier = Modifier.clickable(enabled = !uiState.isUploadingAvatar) {
                            imagePicker.launch("image/*")
                        }
                    )
                    if (uiState.isUploadingAvatar) {
                        AppLoadingIndicator(
                            progress = { uiState.uploadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.size(88.dp),
                            strokeWidth = 3.dp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (uiState.isUploadingAvatar) "上传中…" else "点击更换机器人头像",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            SettingsGroupHeader("基本信息")
            SettingsGroupSurface(isTop = true, isBottom = false) {
                CustomItemCell {
                    OutlinedTextField(
                        state = nameState,
                        label = { Text("机器人名称") },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            SettingsGroupSurface(isTop = false, isBottom = false) {
                CustomItemCell {
                    OutlinedTextField(
                        state = introductionState,
                        label = { Text("机器人简介") },
                        lineLimits = TextFieldLineLimits.MultiLine(2, 5),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            SettingsSwitchItem(
                icon = AppIcons.Lock,
                title = "私有机器人",
                subtitle = "开启后不在机器人商店展示",
                checked = uiState.isPrivate,
                onCheckedChange = viewModel::togglePrivate,
                isTop = false,
                isBottom = true
            )

            SettingsGroupHeader("运行与进群控制")
            SettingsSwitchItem(
                icon = AppIcons.PowerSettingsNew,
                title = "启用机器人",
                subtitle = if (uiState.isStop) "当前已停用，不再接收或发送消息" else "当前运行中",
                checked = !uiState.isStop,
                onCheckedChange = viewModel::toggleBotEnabled,
                isEnabled = !uiState.isSavingStop,
                isTop = true,
                isBottom = false
            )
            SettingsSwitchItem(
                icon = AppIcons.HowToReg,
                title = "自动同意进群",
                subtitle = "被邀请加入群聊时自动通过",
                checked = uiState.alwaysAgree,
                onCheckedChange = viewModel::toggleAlwaysAgree,
                isEnabled = !uiState.isSavingAlwaysAgree,
                isTop = false,
                isBottom = false
            )
            SettingsSwitchItem(
                icon = AppIcons.Shield,
                title = "限制被邀请进群",
                subtitle = "开启后仅允许创建者邀请进群",
                checked = uiState.groupLimit,
                onCheckedChange = viewModel::toggleGroupLimit,
                isEnabled = !uiState.isSavingGroupLimit,
                isTop = false,
                isBottom = true
            )

            SettingsGroupHeader("指令与快捷菜单")
            SettingsItem(
                icon = AppIcons.Code,
                title = "指令管理",
                subtitle = if (uiState.instructions.isEmpty()) {
                    "创建、编辑与排序斜杠指令"
                } else {
                    "已配置 ${uiState.instructions.size} 条指令"
                },
                isTop = true,
                isBottom = false,
                onClick = viewModel::openInstructionSheet
            )
            SettingsItem(
                icon = AppIcons.BottomBar,
                title = "底部快捷菜单",
                subtitle = if (uiState.menus.isEmpty()) {
                    "配置会话输入框上方的快捷按钮、开关与下拉项"
                } else {
                    "已配置 ${uiState.menus.size} 个快捷菜单"
                },
                isTop = false,
                isBottom = true,
                onClick = viewModel::openMenuSheet
            )

            SettingsGroupHeader("消息订阅")
            SettingsGroupSurface(isTop = true, isBottom = false) {
                CustomItemCell {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = uiState.subscribeType == 0,
                            onClick = { viewModel.updateSubscribeType(0) },
                            label = { Text("URL 订阅") }
                        )
                        FilterChip(
                            selected = uiState.subscribeType == 1,
                            onClick = { viewModel.updateSubscribeType(1) },
                            label = { Text("WSS 订阅") }
                        )
                    }
                }
            }
            SettingsGroupSurface(isTop = false, isBottom = true) {
                CustomItemCell {
                    OutlinedTextField(
                        state = linkState,
                        label = { Text("订阅地址") },
                        placeholder = {
                            Text(if (uiState.subscribeType == 1) "wss://..." else "https://...")
                        },
                        supportingText = if (uiState.original?.linkStop == true) {
                            { Text("当前订阅地址已被停用", color = MaterialTheme.colorScheme.error) }
                        } else null,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SettingsGroupHeader("机器人设置 JSON")
            SettingsGroupSurface(isTop = true, isBottom = true) {
                CustomItemCell {
                    OutlinedTextField(
                        state = settingJsonState,
                        label = { Text("settingJson") },
                        placeholder = { Text("[]") },
                        supportingText = { Text("群内机器人设置表单，需为 JSON 数组") },
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace),
                        lineLimits = TextFieldLineLimits.MultiLine(3, 10),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SettingsGroupHeader("Token 与危险操作")
            SettingsItem(
                icon = AppIcons.Key,
                endIcon = if (uiState.tokenVisible) AppIcons.VisibilityOff else AppIcons.Visibility,
                title = if (uiState.tokenVisible) uiState.botToken else maskToken(uiState.botToken),
                subtitle = "点击显示 / 隐藏",
                isTop = true,
                isBottom = false,
                onClick = viewModel::toggleTokenVisible
            )
            SettingsItem(
                endIcon = null,
                icon = AppIcons.ContentCopy,
                title = "复制 Token",
                isEnabled = uiState.botToken.isNotEmpty(),
                isTop = false,
                isBottom = false,
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("bot token", uiState.botToken))
                        )
                        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                    }
                }
            )
            SettingsItem(
                endIcon = null,
                icon = AppIcons.Refresh,
                title = if (uiState.isResettingToken) "重置中…" else "重置 Token",
                subtitle = "旧 Token 将立即失效",
                isDestructive = true,
                isEnabled = !uiState.isResettingToken,
                isTop = false,
                isBottom = false,
                onClick = { viewModel.showResetConfirm(true) }
            )
            SettingsItem(
                endIcon = null,
                icon = AppIcons.Delete,
                title = if (uiState.isDeletingBot) "删除中…" else "删除机器人",
                subtitle = "永久移除该机器人及关联配置",
                isDestructive = true,
                isEnabled = !uiState.isDeletingBot,
                isTop = false,
                isBottom = true,
                onClick = { viewModel.showDeleteConfirm(true) }
            )

            Spacer(Modifier.height(24.dp))
        }
    }

    if (uiState.showInstructionSheet) {
        BotInstructionManageSheet(
            instructions = uiState.instructions,
            isLoading = uiState.isLoadingInstructions,
            isSubmitting = uiState.isSubmittingInstruction,
            sortDirty = uiState.instructionSortDirty,
            onDismiss = viewModel::closeInstructionSheet,
            onMoveInstruction = viewModel::moveInstruction,
            onSaveSort = viewModel::saveInstructionSort,
            onSaveInstruction = viewModel::saveInstruction,
            onDeleteInstruction = viewModel::deleteInstruction
        )
    }

    if (uiState.showMenuSheet) {
        BotMenuManageSheet(
            menus = uiState.menus,
            isLoading = uiState.isLoadingMenus,
            isSubmitting = uiState.isSubmittingMenu,
            onDismiss = viewModel::closeMenuSheet,
            onSaveMenu = viewModel::saveMenu,
            onDeleteMenu = viewModel::deleteMenu
        )
    }

    if (uiState.showResetConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.showResetConfirm(false) },
            title = { Text("重置 Token？") },
            text = { Text("重置后旧 Token 会立即失效，使用旧 Token 的服务需要同步更新。") },
            confirmButton = {
                TextButton(onClick = viewModel::resetToken) {
                    Text("重置", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.showResetConfirm(false) }) { Text("取消") }
            }
        )
    }

    if (uiState.showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.showDeleteConfirm(false) },
            title = { Text("删除机器人？") },
            text = {
                Text("删除后「${uiState.name}」将被永久移除，所有群聊中的该机器人与指令均会失效，无法恢复。")
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isDeletingBot,
                    onClick = viewModel::confirmDeleteBot
                ) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isDeletingBot,
                    onClick = { viewModel.showDeleteConfirm(false) }
                ) { Text("取消") }
            }
        )
    }
}

private fun maskToken(token: String): String = when {
    token.isEmpty() -> "（无）"
    token.length <= 8 -> "••••••••"
    else -> token.take(4) + "••••••••" + token.takeLast(4)
}