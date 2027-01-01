package com.juhao.murexide.ui.conversationdetail

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.components.*
import kotlinx.coroutines.flow.collectLatest

private val MsgTypeOptions = listOf(
    1 to "文本消息",
    2 to "图片消息",
    3 to "Markdown消息",
    4 to "文件消息",
    6 to "帖子消息",
    7 to "表情消息",
    8 to "HTML消息",
    10 to "视频消息",
    11 to "语音消息",
    13 to "语音通话",
    14 to "A2UI消息"
)

private val AutoDeleteOptions = listOf(
    "0" to "关闭自动销毁",
    "3600" to "1 小时后销毁",
    "86400" to "24 小时后销毁",
    "604800" to "7 天后销毁",
    "2592000" to "30 天后销毁"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupSettingsScreen(
    viewModel: GroupSettingsViewModel,
    onBack: () -> Unit,
    onGroupDismissed: () -> Unit = onBack
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val nameState = rememberSyncedTextFieldState(uiState.name, viewModel::updateName)
    val introductionState = rememberSyncedTextFieldState(uiState.introduction, viewModel::updateIntroduction)
    val scrollState = rememberScrollState()

    var showMsgTypeDialog by remember { mutableStateOf(false) }
    var showGroupCodeDialog by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.uploadAvatar(context, uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { event ->
            when (event) {
                is GroupSettingsViewModel.GroupSettingsEvent.ShowToast ->
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                is GroupSettingsViewModel.GroupSettingsEvent.Saved -> onBack()
                is GroupSettingsViewModel.GroupSettingsEvent.GroupDismissed -> onGroupDismissed()
            }
        }
    }

    StyledScaffold(
        title = { Text("群设置") },
        navigationIcon = {
            IconButton(onClick = onBack) {
                AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
            }
        },
        actions = {
            if (uiState.canManage && uiState.isSaving) {
                AppLoadingIndicator(
                    modifier = Modifier
                        .size(24.dp)
                        .padding(end = 4.dp),
                    strokeWidth = 2.dp
                )
            } else if (uiState.canManage) {
                IconButton(onClick = { viewModel.save() }) {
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
            ) {
                AppLoadingIndicator()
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
                        modifier = Modifier.clickable(enabled = uiState.canManage && !uiState.isUploadingAvatar) {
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
                    text = when {
                        uiState.isUploadingAvatar -> "上传中…"
                        uiState.canManage -> "点击更换群头像"
                        else -> "群头像"
                    },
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
                        readOnly = !uiState.canManage,
                        label = { Text("群名称") },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            SettingsGroupSurface(isTop = false, isBottom = true) {
                CustomItemCell {
                    OutlinedTextField(
                        state = introductionState,
                        readOnly = !uiState.canManage,
                        label = { Text("群简介") },
                        lineLimits = TextFieldLineLimits.MultiLine(2, 5),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SettingsGroupHeader("群聊设置")
            SettingsSwitchItem(
                icon = AppIcons.HowToReg,
                title = "进群免审核",
                subtitle = "开启后新成员无需验证直接进群",
                checked = uiState.directJoin,
                isEnabled = uiState.canManage,
                onCheckedChange = viewModel::toggleDirectJoin,
                isTop = true,
                isBottom = false
            )
            SettingsSwitchItem(
                icon = AppIcons.History,
                title = "新成员可见历史消息",
                checked = uiState.historyMsg,
                isEnabled = uiState.canManage,
                onCheckedChange = viewModel::toggleHistoryMsg,
                isTop = false,
                isBottom = false
            )
            SettingsSwitchItem(
                icon = AppIcons.Lock,
                title = "群聊私有",
                subtitle = "开启后需要验证才能加入",
                checked = uiState.isPrivate,
                isEnabled = uiState.canManage,
                onCheckedChange = viewModel::togglePrivate,
                isTop = false,
                isBottom = false
            )
            SettingsSwitchItem(
                icon = AppIcons.VisibilityOff,
                title = "隐藏群成员",
                checked = uiState.hideGroupMembers,
                isEnabled = uiState.canManage,
                onCheckedChange = viewModel::toggleHideMembers,
                isTop = false,
                isBottom = true
            )

            run {
                SettingsGroupHeader("群云盘")
                SettingsSwitchItem(
                    icon = AppIcons.Folder,
                    title = "禁止成员上传到群云盘",
                    subtitle = "开启后仅群主可上传文件",
                    checked = uiState.denyMembersUploadToGroupDisk,
                    isEnabled = uiState.isOwner && !uiState.isSavingDenyUpload,
                    onCheckedChange = viewModel::toggleDenyMembersUploadToGroupDisk,
                    isTop = true,
                    isBottom = true
                )
            }

            run {
                SettingsGroupHeader("高级设置")
                SettingsSwitchItem(
                    icon = AppIcons.MicOff,
                    title = "全员禁言",
                    subtitle = "开启后仅群主和管理员可发言",
                    checked = uiState.isMuteAll,
                    isEnabled = uiState.canManage && !uiState.isSavingMuteAll,
                    onCheckedChange = viewModel::toggleMuteAll,
                    isTop = true,
                    isBottom = false
                )
                SettingsItem(
                    icon = AppIcons.TextFields,
                    title = "消息类型限制",
                    subtitle = if (uiState.limitedMsgType.isEmpty()) {
                        "未限制消息类型"
                    } else {
                        "已限制 ${uiState.limitedMsgType.size} 种消息类型"
                    },
                    isEnabled = uiState.canManage,
                    isTop = false,
                    isBottom = !uiState.isOwner,
                    onClick = { showMsgTypeDialog = true }
                )
                if (uiState.isOwner) {
                    val currentAutoVal = uiState.autoDeleteMessageSeconds.toString()
                    val resolvedOptions = remember(currentAutoVal) {
                        if (AutoDeleteOptions.any { it.first == currentAutoVal }) {
                            AutoDeleteOptions
                        } else {
                            AutoDeleteOptions + (currentAutoVal to "${uiState.autoDeleteMessageSeconds} 秒后销毁")
                        }
                    }
                    SettingsDropdownItem(
                        icon = AppIcons.AccessTime,
                        title = "消息自动销毁",
                        subtitle = "新发送的群消息将在到达指定时长后自动销毁",
                        options = resolvedOptions,
                        selectedValue = currentAutoVal,
                        onOptionSelected = { str ->
                            str.toLongOrNull()?.let(viewModel::setAutoDeleteTimer)
                        },
                        isEnabled = !uiState.isSavingAutoDelete,
                        isTop = false,
                        isBottom = false
                    )
                    SettingsSwitchItem(
                        icon = AppIcons.Explore,
                        title = "加入群聊推荐",
                        subtitle = "允许在发现页群聊推荐列表中展示本群",
                        checked = uiState.recommendation,
                        isEnabled = !uiState.isSavingRecommendation,
                        onCheckedChange = viewModel::toggleRecommendation,
                        isTop = false,
                        isBottom = false
                    )
                    SettingsItem(
                        icon = AppIcons.Key,
                        title = "群口令",
                        subtitle = uiState.groupCode.ifBlank { "设置后可用口令搜索加入群聊" },
                        isTop = false,
                        isBottom = true,
                        onClick = { showGroupCodeDialog = true }
                    )
                }
            }

            if (uiState.isOwner) {
                SettingsGroupHeader("群主操作")
                SettingsItem(
                    icon = AppIcons.SwitchAccount,
                    title = "转让群主",
                    subtitle = "将群主权限移交给群内其他成员",
                    isTop = true,
                    isBottom = false,
                    onClick = viewModel::openTransferOwnerSheet
                )
                SettingsItem(
                    icon = AppIcons.Delete,
                    title = "解散群聊",
                    subtitle = "永久解散此群并移除所有成员",
                    isDestructive = true,
                    isTop = false,
                    isBottom = true,
                    onClick = viewModel::requestDismissGroup
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showMsgTypeDialog) {
        var selected by remember(uiState.limitedMsgType) {
            mutableStateOf(uiState.limitedMsgType)
        }
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isSavingMsgTypeLimit) showMsgTypeDialog = false
            },
            icon = { Icon(AppIcons.TextFields, contentDescription = null) },
            title = { Text("限制群内消息类型") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "勾选后，群内成员将无法发送对应类型的消息",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    MsgTypeOptions.forEach { (type, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !uiState.isSavingMsgTypeLimit) {
                                    selected = if (type in selected) selected - type else selected + type
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = type in selected,
                                onCheckedChange = null,
                                enabled = !uiState.isSavingMsgTypeLimit
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isSavingMsgTypeLimit,
                    onClick = {
                        showMsgTypeDialog = false
                        viewModel.saveMsgTypeLimit(selected)
                    }
                ) {
                    if (uiState.isSavingMsgTypeLimit) {
                        AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("保存")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isSavingMsgTypeLimit,
                    onClick = { showMsgTypeDialog = false }
                ) {
                    Text("取消")
                }
            }
        )
    }

    if (showGroupCodeDialog) {
        var code by remember(uiState.groupCode) {
            mutableStateOf(uiState.groupCode)
        }
        val codeState = rememberSyncedTextFieldState(code) { code = it }
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isSavingGroupCode) showGroupCodeDialog = false
            },
            icon = { Icon(AppIcons.Key, contentDescription = null) },
            title = { Text("群口令") },
            text = {
                OutlinedTextField(
                    state = codeState,
                    label = { Text("群口令（为空删除）") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    enabled = !uiState.isSavingGroupCode,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isSavingGroupCode,
                    onClick = {
                        showGroupCodeDialog = false
                        viewModel.saveGroupCode(code)
                    }
                ) {
                    if (uiState.isSavingGroupCode) {
                        AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("保存")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isSavingGroupCode,
                    onClick = { showGroupCodeDialog = false }
                ) {
                    Text("取消")
                }
            }
        )
    }

    if (uiState.showTransferSheet) {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        ModalBottomSheet(
            onDismissRequest = viewModel::closeTransferOwnerSheet,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = "选择新群主",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "转让后你将变为普通群成员，该操作不可撤销",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                AppSearchBar(
                    query = uiState.transferKeyword,
                    onQueryChange = viewModel::searchTransferMembers,
                    placeholder = "搜索群成员昵称或 ID",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                if (uiState.isLoadingTransferMembers) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                } else if (uiState.transferMembers.isEmpty()) {
                    EmptyPlaceholder(
                        icon = AppIcons.People,
                        title = "暂无可转让的群成员",
                        subtitle = "请确认群内有其他成员后再试",
                        modifier = Modifier.height(220.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(uiState.transferMembers, key = { it.userId }) { member ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.requestTransferTo(member) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Avatar(url = member.avatarUrl, size = 42.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = member.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "ID: ${member.userId}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (member.permissionLevel == 2) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer
                                        ) {
                                            Text(
                                                text = "管理员",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
    }

    uiState.transferTarget?.let { target ->
        AlertDialog(
            onDismissRequest = viewModel::cancelTransferConfirm,
            icon = { Icon(AppIcons.SwitchAccount, contentDescription = null) },
            title = { Text("确认转让群主") },
            text = {
                Text("确定要将群主身份转让给「${target.name}」（ID: ${target.userId}）吗？转让后你将失去群主权限。")
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isTransferringOwner,
                    onClick = viewModel::confirmTransferOwner
                ) {
                    if (uiState.isTransferringOwner) {
                        AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("确认转让", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isTransferringOwner,
                    onClick = viewModel::cancelTransferConfirm
                ) {
                    Text("取消")
                }
            }
        )
    }

    if (uiState.showDismissConfirm) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDismissGroup,
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("解散群聊") },
            text = {
                Text("确定要永久解散「${uiState.name}」吗？解散后所有成员将被移出，群聊无法恢复。")
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isDismissingGroup,
                    onClick = viewModel::confirmDismissGroup
                ) {
                    if (uiState.isDismissingGroup) {
                        AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("确认解散", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isDismissingGroup,
                    onClick = viewModel::cancelDismissGroup
                ) {
                    Text("取消")
                }
            }
        )
    }
}