package com.juhao.murexide.ui.conversationdetail

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupSettingsScreen(
    viewModel: GroupSettingsViewModel,
    onBack: () -> Unit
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
                SettingsItem(
                    icon = AppIcons.TextFields,
                    title = "消息类型限制",
                    subtitle = if (uiState.limitedMsgType.isEmpty()) {
                        "未限制消息类型"
                    } else {
                        "已限制 ${uiState.limitedMsgType.size} 种消息类型"
                    },
                    isEnabled = uiState.canManage,
                    isTop = true,
                    isBottom = !uiState.isOwner,
                    onClick = { showMsgTypeDialog = true }
                )
                if (uiState.isOwner) {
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
}
