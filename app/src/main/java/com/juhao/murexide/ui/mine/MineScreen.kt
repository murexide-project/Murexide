package com.juhao.murexide.ui.mine

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.clickable
import com.juhao.murexide.repository.UserInfo
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.collectLatest
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(
    token: String,
    innerPadding: PaddingValues,
    onSettingsClick: () -> Unit,
    viewModel: MineViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            val application = LocalContext.current.applicationContext
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return MineViewModel(application as android.app.Application, token) as T
            }
        }
    )
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val inviteCodeState by viewModel.inviteCodeState.collectAsStateWithLifecycle()
    val coinRecordsState by viewModel.coinRecordsState.collectAsStateWithLifecycle()
    val medalState by viewModel.medalState.collectAsStateWithLifecycle()
    val blacklistState by viewModel.blacklistState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.eventFlow.collectLatest { event ->
            when (event) {
                is MineViewModel.MineEvent.ShowToast ->
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                is MineViewModel.MineEvent.ProfileUpdated -> {}
            }
        }
    }
    
    val avatarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            viewModel.uploadAndChangeAvatar(context, it)
        }
    }

    val editProfileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.loadUserInfo()
        }
    }

    StyledScaffold(
        title = { Text("我的") },
        actions = {
            IconButton(onClick = onSettingsClick) {
                Icon(AppIcons.Settings, contentDescription = "设置")
            }
        }
    ) {
        when (val state = uiState) {
            is MineUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(it),
                    contentAlignment = Alignment.Center
                ) {
                    AppLoadingIndicator()
                }
            }

            is MineUiState.Error -> {
                EmptyPlaceholder(
                    icon = AppIcons.Warning,
                    title = "加载失败",
                    subtitle = state.message,
                    primaryButton = {
                        Button(onClick = { viewModel.loadUserInfo() }) {
                            Text("重试")
                        }
                    }
                )
            }

            is MineUiState.Success -> {
                MineContent(
                    innerPadding = innerPadding,
                    userInfo = state.userInfo,
                    medalCount = state.medals.size,
                    onlineDay = state.onlineDay,
                    continuousOnlineDay = state.continuousOnlineDay,
                    scrollState = scrollState,
                    paddingValues = it,
                    introduction = state.introduction,
                    onEditProfileClick = {
                        editProfileLauncher.launch(
                            EditProfileActivity.createIntent(context, token)
                        )
                    },
                    onAvatarEditClick = {
                        avatarLauncher.launch("image/*")
                    },
                    onInviteCodeClick = viewModel::openInviteCodeEditor,
                    onCoinRecordsClick = viewModel::openCoinRecords,
                    onMedalsClick = viewModel::openMedalSheet,
                    onBlacklistClick = viewModel::openBlacklistSheet
                )

                if (state.isUploadingAvatar) {
                    UploadProgressDialog(progress = state.uploadProgress)
                }

                if (inviteCodeState.isVisible) {
                    ChangeInvitationCodeDialog(
                        code = inviteCodeState.code,
                        isLoading = inviteCodeState.isLoading,
                        error = inviteCodeState.error,
                        onCodeChange = viewModel::updateInviteCode,
                        onConfirm = viewModel::confirmInviteCode,
                        onDismiss = viewModel::dismissInviteCodeEditor
                    )
                }

                if (coinRecordsState.isVisible) {
                    CoinRecordsBottomSheet(
                        currentCoin = state.userInfo.coin,
                        records = coinRecordsState.records,
                        isLoading = coinRecordsState.isLoading,
                        error = coinRecordsState.error,
                        onRetry = viewModel::loadCoinRecords,
                        onDismiss = viewModel::dismissCoinRecords
                    )
                }

                if (medalState.isVisible) {
                    MedalManageBottomSheet(
                        medals = medalState.medals,
                        isLoading = medalState.isLoading,
                        isSaving = medalState.isSaving,
                        error = medalState.error,
                        onRetry = viewModel::loadMedals,
                        onSave = viewModel::saveMedalSort,
                        onDismiss = viewModel::dismissMedalSheet
                    )
                }

                if (blacklistState.isVisible) {
                    BlacklistManageBottomSheet(
                        users = blacklistState.users,
                        isLoading = blacklistState.isLoading,
                        unblockingUserId = blacklistState.unblockingUserId,
                        error = blacklistState.error,
                        onRetry = viewModel::loadBlacklist,
                        onOpenUser = { target ->
                            ConversationDetailActivity.start(
                                context = context,
                                chatId = target.userId,
                                chatType = 1,
                                chatName = target.name,
                                chatAvatar = target.avatarUrl
                            )
                        },
                        onUnblock = viewModel::unblockFromSheet,
                        onDismiss = viewModel::dismissBlacklistSheet
                    )
                }
            }
        }
    }
}

@Composable
fun UploadProgressDialog(progress: Float) {
    Dialog(
        onDismissRequest = { },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.width(280.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "正在上传头像",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(24.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MineContent(
    innerPadding: PaddingValues,
    userInfo: UserInfo,
    medalCount: Int,
    onlineDay: Int?,
    continuousOnlineDay: Int?,
    introduction: String,
    scrollState: ScrollState,
    paddingValues: PaddingValues,
    onEditProfileClick: () -> Unit,
    onAvatarEditClick: () -> Unit,
    onInviteCodeClick: () -> Unit,
    onCoinRecordsClick: () -> Unit,
    onMedalsClick: () -> Unit,
    onBlacklistClick: () -> Unit
) {
    var isPhoneVisible by remember { mutableStateOf(false) }
    var isEmailVisible by remember { mutableStateOf(false) }

    val displayPhone = if (isPhoneVisible) {
        userInfo.phone.ifEmpty { "未绑定" }
    } else {
        maskPhoneNumber(userInfo.phone)
    }

    val displayEmail = if (isEmailVisible) {
        userInfo.email.ifEmpty { "未设置" }
    } else {
        maskEmail(userInfo.email)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(paddingValues)
    ) {
        ProfileCard(
            userInfo = userInfo,
            introduction = introduction,
            onEditProfileClick = onEditProfileClick,
            onAvatarEditClick = onAvatarEditClick,
            onCoinClick = onCoinRecordsClick,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        ActivityOverviewCard(
            onlineDay = onlineDay,
            continuousOnlineDay = continuousOnlineDay,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        SettingsGroupHeader("账号信息")
        InfoItem(
            icon = AppIcons.Phone,
            title = "手机号",
            value = displayPhone,
            endIcon = if (isPhoneVisible) AppIcons.Visibility else AppIcons.VisibilityOff,
            isTop = true,
            isBottom = false,
            onClick = { isPhoneVisible = !isPhoneVisible }
        )
        InfoItem(
            icon = AppIcons.Email,
            title = "邮箱",
            value = displayEmail,
            endIcon = if (isEmailVisible) AppIcons.Visibility else AppIcons.VisibilityOff,
            isTop = false,
            isBottom = false,
            onClick = { isEmailVisible = !isEmailVisible }
        )
        InfoItem(
            icon = AppIcons.CardGiftcard,
            title = "邀请码",
            value = userInfo.invitationCode.ifEmpty { "未设置" },
            endIcon = AppIcons.Edit,
            isTop = false,
            isBottom = true,
            onClick = onInviteCodeClick
        )

        SettingsGroupHeader("资产与隐私")
        InfoItem(
            icon = AppIcons.MonetizationOn,
            title = "金币收支记录",
            value = "查看近期金币流水明细",
            endIcon = AppIcons.ChevronRight,
            isTop = true,
            isBottom = false,
            onClick = onCoinRecordsClick
        )
        InfoItem(
            icon = AppIcons.WorkspacePremium,
            title = "我的勋章",
            value = if (medalCount > 0) "已佩戴 $medalCount 枚勋章，点击管理与排序" else "管理勋章佩戴与展示顺序",
            endIcon = AppIcons.ChevronRight,
            isTop = false,
            isBottom = false,
            onClick = onMedalsClick
        )
        InfoItem(
            icon = AppIcons.Shield,
            title = "黑名单管理",
            value = "查看或移出已屏蔽的用户",
            endIcon = AppIcons.ChevronRight,
            isTop = false,
            isBottom = true,
            onClick = onBlacklistClick
        )

        Spacer(modifier = Modifier.height(innerPadding.calculateBottomPadding()))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActivityOverviewCard(
    onlineDay: Int?,
    continuousOnlineDay: Int?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = MaterialShapes.Square.toShape(),
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AppIcons.LocalFireDepartment,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActivityMetric(
                    label = "在线天数",
                    value = onlineDay,
                    modifier = Modifier.weight(1f)
                )

                VerticalDivider(
                    modifier = Modifier.height(38.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ActivityMetric(
                    label = "连续在线",
                    value = continuousOnlineDay,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ActivityMetric(
    label: String,
    value: Int?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value?.let { "$it 天" } ?: "—",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileCard(
    userInfo: UserInfo,
    introduction: String,
    onEditProfileClick: () -> Unit,
    onAvatarEditClick: () -> Unit,
    onCoinClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val formattedCoin = remember(userInfo.coin) {
        NumberFormat.getNumberInstance().apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }.format(userInfo.coin)
    }

    Surface(
        onClick = onEditProfileClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Avatar(
                        url = userInfo.avatarUrl,
                        size = 72.dp,
                        modifier = Modifier.clickable {
                            onAvatarEditClick()
                        }
                    )

                    Surface(
                        shape = MaterialShapes.Circle.toShape(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .size(26.dp)
                            .offset(x = 3.dp, y = 3.dp)
                            .clickable {
                                onAvatarEditClick()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppIcons.Edit,
                                contentDescription = "修改头像",
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userInfo.name.ifEmpty { "未知" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = "ID: ${userInfo.id}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (introduction.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = introduction,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = "编辑资料",
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProfileStat(
                    icon = AppIcons.Verified,
                    label = "用户等级",
                    value = if (userInfo.isVip) "会员" else "普通用户",
                    modifier = Modifier.weight(1f)
                )

                ProfileStat(
                    icon = AppIcons.MonetizationOn,
                    label = "金币",
                    value = formattedCoin,
                    onClick = onCoinClick,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ProfileStat(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

fun maskPhoneNumber(phone: String): String {
    return if (phone.isEmpty()) {
        "未绑定"
    } else if (phone.length >= 2) {
        phone.first() + "*".repeat(phone.length - 2) + phone.last()
    } else {
        phone
    }
}

fun maskEmail(email: String): String {
    return if (email.isEmpty()) {
        "未设置"
    } else {
        val atIndex = email.indexOf('@')
        if (atIndex > 0) {
            "*".repeat(atIndex) + email.substring(atIndex)
        } else {
            "*".repeat(email.length)
        }
    }
}

@Composable
private fun InfoItem(
    icon: ImageVector,
    title: String,
    value: String,
    endIcon: ImageVector? = null,
    isTop: Boolean = false,
    isBottom: Boolean = false,
    onClick: () -> Unit = {}
) {
    SettingsItem(
        icon = icon,
        endIcon = endIcon,
        title = title,
        subtitle = value,
        isTop = isTop,
        isBottom = isBottom,
        onClick = onClick
    )
}
