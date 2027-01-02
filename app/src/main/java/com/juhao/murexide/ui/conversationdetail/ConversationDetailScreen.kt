package com.juhao.murexide.ui.conversationdetail

import android.content.ClipData
import android.content.Intent
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.LocalImageLoader
import coil.request.ImageRequest
import coil.Coil
import com.juhao.murexide.data.BaItem
import com.juhao.murexide.data.BotItem
import com.juhao.murexide.data.BotSettingsFieldType
import com.juhao.murexide.data.BotUserSettingsItem
import com.juhao.murexide.data.ConversationDetail
import com.juhao.murexide.data.GroupBotPermission
import com.juhao.murexide.data.GroupMember
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.StickerDirectoryPack
import com.juhao.murexide.data.resolveStickerUrl
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AppFilledIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.ui.chat.components.formatVideoDuration
import com.juhao.murexide.ui.chat.components.requiresLegacyWritePermission
import com.juhao.murexide.ui.chat.components.saveBitmapToGallery
import com.juhao.murexide.ui.chatsearch.ChatSearchActivity
import com.juhao.murexide.ui.share.ShareReceiverActivity
import com.juhao.murexide.ui.sticker.StickerDetailActivity
import com.juhao.murexide.ui.theme.LocalLiquidGlassBackdrop
import com.juhao.murexide.ui.theme.LocalLiquidGlassEnabled
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.ui.theme.resolvedLiquidGlassContentColor
import com.juhao.murexide.utils.QiniuUploader
import com.juhao.murexide.utils.QrCodeGenerator
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
private fun detailGlassColor(color: Color): Color = color.copy(
    alpha = if (LocalLiquidGlassEnabled.current) 0.64f else color.alpha
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationDetailScreen(
    viewModel: ConversationDetailViewModel,
    onBack: () -> Unit,
    bigScreenMode: Boolean = false,
    onEnterChat: (ConversationDetail) -> Unit,
    onEditGroup: (ConversationDetail) -> Unit = {},
    onEditBot: (ConversationDetail) -> Unit = {},
    onOpenTagManage: (ConversationDetail, Boolean) -> Unit = { _, _ -> },
    onOpenMember: (GroupMember) -> Unit = {},
    onOpenBoard: (BaItem) -> Unit = {},
    onInviteBotToGroup: (ConversationDetail) -> Unit = {},
    onLeaveGroup: () -> Unit = {},
    refreshSignal: Int = 0,
    currentUserId: String
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val shareState by viewModel.shareState.collectAsStateWithLifecycle()
    val backgroundUploadState by viewModel.backgroundUploadState.collectAsStateWithLifecycle()
    val inviteFriendState by viewModel.inviteFriendState.collectAsStateWithLifecycle()
    LaunchedEffect(refreshSignal) {
        if (refreshSignal > 0) viewModel.loadDetail()
    }
    val context = LocalContext.current
    val liquidBackdrop = LocalLiquidGlassBackdrop.current
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showMore by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var uploadingBackground by remember { mutableStateOf(false) }
    val groupListState = rememberLazyListState()
    val userListState = rememberLazyListState()
    val botListState = rememberLazyListState()
    val density = LocalDensity.current
    val fadeThresholdPx = with(density) { 130.dp.toPx() }

    val detail = state.detail
    val currentListState = when (detail?.chatType) {
        2 -> groupListState
        1 -> userListState
        else -> botListState
    }
    val titleAlpha by remember(currentListState, fadeThresholdPx) {
        derivedStateOf {
            when {
                currentListState.firstVisibleItemIndex > 0 -> 1f
                else -> (currentListState.firstVisibleItemScrollOffset / fadeThresholdPx)
                    .coerceIn(0f, 1f)
            }
        }
    }

    val subtitleText: String = when {
        detail == null -> ""
        detail.chatType == 2 -> "${detail.memberCount ?: 0} 位成员"
        detail.chatType == 3 -> "${detail.usageCount ?: 0} 人使用"
        else -> {
            val ip = detail.ipGeo?.takeIf { it.isNotBlank() }
            if (ip != null) "ID: ${detail.chatId}  IP:$ip" else "ID: ${detail.chatId}"
        }
    }

    val backgroundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            uploadingBackground = true
            QiniuUploader(
                context = context,
                userToken = viewModel.token,
                uploadType = 1
            ).uploadFromUri(context, uri)
                .onSuccess { response -> viewModel.setChatBackground(response.key) }
                .onFailure { e ->
                    Toast.makeText(context, e.message ?: "上传失败", Toast.LENGTH_SHORT).show()
                }
            uploadingBackground = false
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }
    LaunchedEffect(state.hasLeft) {
        if (state.hasLeft) onLeaveGroup()
    }

    StyledScaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        title = {
            if (!bigScreenMode && detail != null) {
                SelectionContainer {
                    Column {
                        Text(
                            text = detail.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.alpha(titleAlpha)
                        )
                        if (subtitleText.isNotBlank()) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.alpha(titleAlpha)
                            )
                        }
                    }
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) { AutoMirroredIcon(AppIcons.ArrowBack, "返回") }
        },
        actions = {
            val group = detail?.takeIf { it.chatType == 2 }
            if (group != null) {
                IconButton(onClick = { onEditGroup(group) }) {
                    Icon(AppIcons.Settings, "群设置")
                }
            }
            val bot = detail?.takeIf {
                it.chatType == 3 && !it.createBy.isNullOrEmpty() && it.createBy == currentUserId
            }
            if (bot != null) {
                IconButton(onClick = { onEditBot(bot) }) {
                    Icon(AppIcons.Edit, "编辑机器人")
                }
            }
            IconButton(
                onClick = {
                    showMore = false
                    viewModel.openShareDialog()
                }
            ) {
                Icon(AppIcons.Share, null)
            }
            Box {
                IconButton(
                    onClick = { showMore = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(AppIcons.MoreVert, contentDescription = "更多")
                }
                ExpressiveDropdownMenu(
                    expanded = showMore,
                    onDismissRequest = { showMore = false }
                ) {
                    if (state.isAdded == true) {
                        DropdownMenuItem(
                            text = { Text("搜索聊天记录") },
                            leadingIcon = { Icon(AppIcons.Search, null) },
                            onClick = {
                                showMore = false
                                detail?.let { d ->
                                    ChatSearchActivity.start(
                                        context = context,
                                        chatId = d.chatId,
                                        chatType = d.chatType,
                                        chatName = d.name
                                    )
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("设置会话背景") },
                            leadingIcon = { Icon(AppIcons.Image, null) },
                            onClick = {
                                showMore = false
                                backgroundPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                    if (detail?.chatType == 1 && detail.chatId != currentUserId) {
                        if (state.isAdded == true) {
                            DropdownMenuItem(
                                text = { Text("设置备注") },
                                leadingIcon = { Icon(AppIcons.DriveFileRenameOutline, null) },
                                onClick = {
                                    showMore = false
                                    viewModel.openRemarkSheet()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(if (state.isBlocked) "移出黑名单" else "加入黑名单")
                            },
                            leadingIcon = {
                                Icon(
                                    if (state.isBlocked) AppIcons.LockOpen else AppIcons.Lock,
                                    null
                                )
                            },
                            enabled = !state.isUpdatingBlock,
                            onClick = {
                                showMore = false
                                viewModel.toggleBlockUser()
                            }
                        )
                    }
                    if (group != null) {
                        DropdownMenuItem(
                            text = { Text("群标签") },
                            leadingIcon = { Icon(AppIcons.Tag, null) },
                            onClick = {
                                showMore = false
                                onOpenTagManage(group, group.permissionLevel >= 2)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("刷新") },
                        leadingIcon = { Icon(AppIcons.Refresh, null) },
                        onClick = {
                            showMore = false
                            viewModel.loadDetail()
                            if (group != null) {
                                viewModel.loadMembers(refresh = true)
                                viewModel.loadGroupBots(refresh = true)
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("举报", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                AppIcons.Report,
                                null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            showMore = false
                            showReportDialog = true
                        }
                    )
                }
            }
        },
    ) { padding ->
        CompositionLocalProvider(LocalLiquidGlassBackdrop provides liquidBackdrop) {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    detail == null && state.isLoading -> Box(
                        Modifier.fillMaxSize().padding(padding),
                        Alignment.Center
                    ) { AppLoadingIndicator() }

                    detail == null || state.error != null -> EmptyPlaceholder(
                        modifier = Modifier.padding(padding),
                        icon = AppIcons.Warning,
                        title = "加载失败",
                        subtitle = state.error,
                        primaryButton = {
                            Button(onClick = viewModel::loadDetail) {
                                Text("重试")
                            }
                        }
                    )

                    else -> ConversationDetailContent(
                        innerPadding = padding,
                        bigScreenMode = bigScreenMode,
                        detail = detail,
                        currentUserId = currentUserId,
                        listState = when (detail.chatType) {
                            2 -> groupListState
                            1 -> userListState
                            else -> botListState
                        },
                        selectedTab = state.selectedTab,
                        members = state.members,
                        bots = state.groupBots,
                        media = state.mediaMessages,
                        isAdded = state.isAdded,
                        isAdding = state.isAdding,
                        isLeaving = state.isLeaving,
                        isLoadingMembers = state.isLoadingMembers,
                        isLoadingMoreMembers = state.isLoadingMoreMembers,
                        hasMoreMembers = state.hasMoreMembers,
                        isLoadingBots = state.isLoadingGroupBots,
                        hasLoadedBots = state.hasLoadedGroupBots,
                        isLoadingHistory = state.isLoadingHistory,
                        hasMoreHistory = state.hasMoreHistory,
                        isChangingMute = state.isChangingMute,
                        memberKeyword = state.memberKeyword,
                        titleFadeAlpha = titleAlpha,
                        onAdd = viewModel::addChat,
                        onMessage = { onEnterChat(detail) },
                        onMute = viewModel::toggleMute,
                        onLeave = { showLeaveConfirm = true },
                        onTabSelected = viewModel::selectTab,
                        onMemberSearch = viewModel::searchMembers,
                        onInviteFriends = viewModel::loadInviteFriends,
                        onLoadMembers = { viewModel.loadMembers() },
                        onLoadHistory = viewModel::loadMoreHistory,
                        onOpenMember = onOpenMember,
                        canManageMembers = detail.permissionLevel >= 2,
                        isGroupOwner = detail.permissionLevel == 100,
                        onKickMember = viewModel::requestKickMember,
                        onGagMember = viewModel::requestGagMember,
                        onAdminToggle = viewModel::requestAdminToggle,
                        canManageBots = detail.permissionLevel >= 2,
                        onRemoveBot = viewModel::requestRemoveBot,
                        onBotPermission = viewModel::requestBotPermission,
                        onBotSettings = viewModel::requestBotSettings,
                        onOpenBot = { bot ->
                            ConversationDetailActivity.start(
                                context = context,
                                chatId = bot.id,
                                chatType = 3,
                                chatName = bot.name,
                                chatAvatar = bot.avatarUrl
                            )
                        },
                        onInviteToGroup = { onInviteBotToGroup(detail) },
                        createdBoards = state.createdBoards,
                        isLoadingCreatedBoards = state.isLoadingCreatedBoards,
                        hasLoadedCreatedBoards = state.hasLoadedCreatedBoards,
                        onOpenBoard = onOpenBoard,
                        createdStickerPacks = state.createdStickerPacks,
                        createdStickerPackCovers = state.createdStickerPackCovers,
                        isLoadingCreatedStickerPacks = state.isLoadingCreatedStickerPacks,
                        hasLoadedCreatedStickerPacks = state.hasLoadedCreatedStickerPacks,
                        onRequestStickerPackCovers = viewModel::ensureStickerPackCoversLoaded,
                        onOpenStickerPack = { pack ->
                            StickerDetailActivity.start(
                                context = context,
                                packId = pack.id,
                                token = viewModel.token,
                                currentUserId = currentUserId,
                                stickerUrl = state.createdStickerPackCovers[pack.id]
                            )
                        },
                        onEditRemark = viewModel::openRemarkSheet
                    )
                }
            }
        }
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { if (!state.isLeaving) showLeaveConfirm = false },
            icon = { Icon(AppIcons.Warning, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("删除会话") },
            text = { Text("确定要永久删除会话吗？将会删除/退出此会话。") },
            confirmButton = {
                TextButton(
                    enabled = !state.isLeaving,
                    onClick = viewModel::deleteChat
                ) {
                    if (state.isLeaving) AppLoadingIndicator(
                        Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    else Text("确定", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.isLeaving,
                    onClick = { showLeaveConfirm = false }) { Text("取消") }
            }
        )
    }

    if (uploadingBackground || backgroundUploadState.isUploading) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在设置背景") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppLoadingIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("上传并保存中…")
                }
            },
            confirmButton = {}
        )
    }

    if (showReportDialog && detail != null) {
        ReportDialog(
            token = viewModel.token,
            chatId = detail.chatId,
            chatType = detail.chatType,
            chatName = detail.name,
            onDismiss = { showReportDialog = false },
            onSuccess = {
                showReportDialog = false
                scope.launch { snackbars.showSnackbar("举报已提交，感谢你的反馈") }
            }
        )
    }

    MemberManagementDialogs(
        kickTarget = state.kickTarget,
        gagTarget = state.gagTarget,
        adminTarget = state.adminTarget,
        showKickConfirm = state.showKickConfirm,
        showGagDialog = state.showGagDialog,
        showAdminConfirm = state.showAdminConfirm,
        onDismiss = viewModel::dismissMemberActionDialogs,
        onConfirmKick = viewModel::confirmKickMember,
        onConfirmGag = viewModel::confirmGagMember,
        onConfirmAdminToggle = viewModel::confirmAdminToggle
    )

    BotManagementDialogs(
        removeBotTarget = state.removeBotTarget,
        showRemoveBotConfirm = state.showRemoveBotConfirm,
        permissionTarget = state.botPermissionTarget,
        showPermissionDialog = state.showBotPermissionDialog,
        permission = state.botPermission,
        isLoadingPermission = state.isLoadingBotPermission,
        isSavingPermission = state.isSavingBotPermission,
        onDismiss = viewModel::dismissBotDialogs,
        onConfirmRemove = viewModel::confirmRemoveBot,
        onPermissionChange = viewModel::updateBotPermission,
        onSavePermission = viewModel::saveBotPermission
    )

    BotSettingsDialog(
        target = state.botSettingsTarget,
        showDialog = state.showBotSettingsDialog,
        items = state.botSettingsItems,
        isLoading = state.isLoadingBotSettings,
        isSaving = state.isSavingBotSettings,
        onDismiss = viewModel::dismissBotSettings,
        onSave = viewModel::saveBotSettings
    )

    InviteFriendsDialog(
        state = inviteFriendState,
        currentMembers = state.members,
        onDismiss = viewModel::closeInviteFriends,
        onInvite = viewModel::inviteFriend,
        onRetry = viewModel::loadInviteFriends
    )

    ShareLinkSheet(
        shareState = shareState,
        chatId = detail?.chatId.orEmpty(),
        chatAvatar = detail?.avatarUrl.orEmpty(),
        onDismiss = viewModel::closeShareDialog,
        onRetry = viewModel::openShareDialog,
        onShareCard = {
            val html = viewModel.buildShareCardHtml()
            viewModel.closeShareDialog()
            if (html == null) {
                Toast.makeText(context, "无法生成分享卡片", Toast.LENGTH_SHORT).show()
            } else {
                val intent = Intent(context, ShareReceiverActivity::class.java).apply {
                    action = Intent.ACTION_SEND
                    type = "text/html"
                    putExtra(Intent.EXTRA_TEXT, html)
                }
                context.startActivity(intent)
            }
        }
    )

    if (state.showRemarkSheet && detail != null && detail.chatType == 1) {
        FriendRemarkBottomSheet(
            detail = detail,
            isSaving = state.isSavingRemark,
            onDismiss = viewModel::closeRemarkSheet,
            onSave = viewModel::saveFriendRemark
        )
    }
}

@Composable
private fun InviteFriendsDialog(
    state: InviteFriendState,
    currentMembers: List<GroupMember>,
    onDismiss: () -> Unit,
    onInvite: (String) -> Unit,
    onRetry: () -> Unit
) {
    if (!state.isOpen) return
    var query by remember { mutableStateOf("") }
    val memberIds = remember(currentMembers) { currentMembers.map { it.userId }.toSet() }
    val keyword = query.trim()
    val friends = remember(state.friends, memberIds, keyword) {
        state.friends.filter { friend ->
            friend.chatId !in memberIds && (keyword.isEmpty() ||
                friend.name.contains(keyword, ignoreCase = true) ||
                friend.remark.orEmpty().contains(keyword, ignoreCase = true) ||
                friend.chatId.contains(keyword))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择好友") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isLoading) {
                    LoadingContent()
                } else if (state.loadError != null) {
                    Text(state.loadError, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text("重试") }
                } else {
                    AppSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "搜索好友",
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.invitingFriendId == null
                    )
                    state.inviteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (friends.isEmpty()) {
                        Text(if (keyword.isEmpty()) "暂无可邀请的好友" else "没有匹配的好友")
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                            items(friends, key = { it.chatId }) { friend ->
                                val name = friend.remark.orEmpty().ifBlank { friend.name.ifBlank { friend.chatId } }
                                ListItem(
                                    leadingContent = { Avatar(url = friend.avatarUrl, size = 40.dp) },
                                    supportingContent = { Text(friend.chatId, maxLines = 1) },
                                    trailingContent = {
                                        IconButton(
                                            enabled = state.invitingFriendId == null,
                                            onClick = { onInvite(friend.chatId) }
                                        ) {
                                            if (state.invitingFriendId == friend.chatId) {
                                                AppLoadingIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(AppIcons.PersonAdd, contentDescription = "邀请 $name")
                                            }
                                        }
                                    }
                                ) {
                                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = state.invitingFriendId == null, onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ConversationDetailContent(
    innerPadding: PaddingValues,
    bigScreenMode: Boolean,
    detail: ConversationDetail,
    currentUserId: String,
    listState: LazyListState,
    selectedTab: Int,
    members: List<GroupMember>,
    bots: List<BotItem>,
    media: List<MessageItem>,
    isAdded: Boolean?,
    isAdding: Boolean,
    isLeaving: Boolean,
    isLoadingMembers: Boolean,
    isLoadingMoreMembers: Boolean,
    hasMoreMembers: Boolean,
    isLoadingBots: Boolean,
    hasLoadedBots: Boolean,
    isLoadingHistory: Boolean,
    hasMoreHistory: Boolean,
    isChangingMute: Boolean,
    memberKeyword: String,
    titleFadeAlpha: Float,
    onAdd: () -> Unit,
    onMessage: () -> Unit,
    onMute: () -> Unit,
    onLeave: () -> Unit,
    onTabSelected: (Int) -> Unit,
    onMemberSearch: (String) -> Unit,
    onInviteFriends: () -> Unit,
    onLoadMembers: () -> Unit,
    onLoadHistory: () -> Unit,
    onOpenMember: (GroupMember) -> Unit,
    canManageMembers: Boolean,
    isGroupOwner: Boolean,
    onKickMember: (GroupMember) -> Unit,
    onGagMember: (GroupMember) -> Unit,
    onAdminToggle: (GroupMember) -> Unit,
    canManageBots: Boolean,
    onRemoveBot: (BotItem) -> Unit,
    onBotPermission: (BotItem) -> Unit,
    onBotSettings: (BotItem) -> Unit,
    onOpenBot: (BotItem) -> Unit,
    onInviteToGroup: () -> Unit,
    createdBoards: List<BaItem>,
    isLoadingCreatedBoards: Boolean,
    hasLoadedCreatedBoards: Boolean,
    onOpenBoard: (BaItem) -> Unit,
    createdStickerPacks: List<StickerDirectoryPack> = emptyList(),
    createdStickerPackCovers: Map<Long, String> = emptyMap(),
    isLoadingCreatedStickerPacks: Boolean = false,
    hasLoadedCreatedStickerPacks: Boolean = false,
    onRequestStickerPackCovers: () -> Unit = {},
    onOpenStickerPack: (StickerDirectoryPack) -> Unit = {},
    onEditRemark: () -> Unit = {}
) {
    val chatType = detail.chatType
    val isGroup = chatType == 2
    val isBot = chatType == 3
    val isUser = chatType == 1
    val isCurrentUser = isUser && detail.chatId == currentUserId
    val context = LocalContext.current
    val cardColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val mediaRows = media.chunked(3)
    var introductionExpanded by remember(detail.chatId) { mutableStateOf(false) }
    var createdBoardsExpanded by remember(detail.chatId) { mutableStateOf(false) }
    var createdStickersExpanded by remember(detail.chatId) { mutableStateOf(false) }

    LaunchedEffect(
        listState,
        selectedTab,
        isGroup,
        isAdded,
        members.size,
        hasMoreMembers,
        isLoadingMembers,
        isLoadingMoreMembers,
        mediaRows.size,
        hasMoreHistory,
        isLoadingHistory
    ) {
        if (isAdded != true) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (totalItems <= 0) return@collect
            val nearEnd = lastVisible >= totalItems - 3
            if (isGroup && selectedTab == 0 && nearEnd &&
                hasMoreMembers && !isLoadingMembers && !isLoadingMoreMembers
            ) {
                onLoadMembers()
            }
            val isMediaTab = (isGroup && selectedTab == 2) || (isUser || isBot)
            if (isMediaTab && nearEnd && hasMoreHistory && !isLoadingHistory) {
                onLoadHistory()
            }
        }
    }

    val bodyContent: LazyListScope.() -> Unit = {
        if (isGroup && isAdded == true) {
            item(key = "tabs") {
                CapsuleTabBar(
                    tabs = listOf("成员", "机器人", "媒体", "群云盘"),
                    selectedTabIndex = selectedTab,
                    onTabSelected = { index ->
                        if (index == 3) {
                            DiskActivity.start(
                                context = context,
                                chatId = detail.chatId,
                                canManage = detail.permissionLevel >= 2
                            )
                        } else {
                            onTabSelected(index)
                        }
                    },
                    modifier = Modifier.padding(12.dp)
                )
            }
            when (selectedTab) {
                0 -> memberTabItems(
                    cardColor = cardColor,
                    members = members,
                    isLoadingMembers = isLoadingMembers,
                    isLoadingMoreMembers = isLoadingMoreMembers,
                    hasMoreMembers = hasMoreMembers,
                    memberKeyword = memberKeyword,
                    onMemberSearch = onMemberSearch,
                    onInviteFriends = onInviteFriends,
                    onOpenMember = onOpenMember,
                    canManageMembers = canManageMembers,
                    isGroupOwner = isGroupOwner,
                    onKickMember = onKickMember,
                    onGagMember = onGagMember,
                    onAdminToggle = onAdminToggle
                )
                1 -> botTabItems(
                    cardColor = cardColor,
                    bots = bots,
                    isLoadingBots = isLoadingBots,
                    hasLoadedBots = hasLoadedBots,
                    canManageBots = canManageBots,
                    onOpenBot = onOpenBot,
                    onRemoveBot = onRemoveBot,
                    onBotPermission = onBotPermission,
                    onBotSettings = onBotSettings
                )
                else -> mediaTabItems(
                    cardColor = cardColor,
                    mediaRows = mediaRows,
                    media = media,
                    detail = detail,
                    isLoadingHistory = isLoadingHistory,
                    hasMoreHistory = hasMoreHistory,
                    isTop = true
                )
            }
        } else if (isUser || isBot) {
            item(key = "info") {
                DetailInfoCard(
                    detail = detail,
                    isBot = isBot,
                    canEditRemark = isUser && !isCurrentUser && isAdded == true,
                    onEditRemark = onEditRemark,
                    createdBoards = createdBoards,
                    createdBoardsExpanded = createdBoardsExpanded,
                    onCreatedBoardsClick = { createdBoardsExpanded = !createdBoardsExpanded },
                    isLoadingCreatedBoards = isLoadingCreatedBoards,
                    hasLoadedCreatedBoards = hasLoadedCreatedBoards,
                    onOpenBoard = onOpenBoard,
                    createdStickerPacks = createdStickerPacks,
                    createdStickerPackCovers = createdStickerPackCovers,
                    createdStickersExpanded = createdStickersExpanded,
                    onCreatedStickersClick = {
                        val next = !createdStickersExpanded
                        createdStickersExpanded = next
                        if (next) {
                            onRequestStickerPackCovers()
                        }
                    },
                    isLoadingCreatedStickerPacks = isLoadingCreatedStickerPacks,
                    hasLoadedCreatedStickerPacks = hasLoadedCreatedStickerPacks,
                    onOpenStickerPack = onOpenStickerPack
                )
            }
            mediaTabItems(
                cardColor = cardColor,
                mediaRows = mediaRows,
                media = media,
                detail = detail,
                isLoadingHistory = isLoadingHistory,
                hasMoreHistory = hasMoreHistory,
                isTop = false
            )
        }
    }

    if (bigScreenMode) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(0.38f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
            ) {
                DetailHeader(
                    detail = detail,
                    isCurrentUser = isCurrentUser,
                    isBot = isBot,
                    isAdded = isAdded,
                    isAdding = isAdding,
                    isLeaving = isLeaving,
                    isChangingMute = isChangingMute,
                    introductionExpanded = introductionExpanded,
                    titleFadeAlpha = 0f,
                    bigScreenMode = true,
                    onIntroductionClick = { introductionExpanded = true },
                    onAdd = onAdd,
                    onMessage = onMessage,
                    onMute = onMute,
                    onLeave = onLeave,
                    onInviteToGroup = if (isBot) onInviteToGroup else null
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(0.62f)
                    .fillMaxHeight(),
                contentPadding = innerPadding
            ) {
                item(key = "header-actions") {
                    DetailActionsAndInfo(
                        detail = detail,
                        isCurrentUser = isCurrentUser,
                        isBot = isBot,
                        isAdded = isAdded,
                        isAdding = isAdding,
                        isLeaving = isLeaving,
                        isChangingMute = isChangingMute,
                        introductionExpanded = introductionExpanded,
                        bigScreenMode = true,
                        onIntroductionClick = { introductionExpanded = true },
                        onAdd = onAdd,
                        onMessage = onMessage,
                        onMute = onMute,
                        onLeave = onLeave,
                        onInviteToGroup = if (isBot) onInviteToGroup else null
                    )
                }
                bodyContent()
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding
        ) {
            item(key = "header") {
                DetailHeader(
                    detail = detail,
                    isCurrentUser = isCurrentUser,
                    isBot = isBot,
                    isAdded = isAdded,
                    isAdding = isAdding,
                    isLeaving = isLeaving,
                    isChangingMute = isChangingMute,
                    introductionExpanded = introductionExpanded,
                    titleFadeAlpha = titleFadeAlpha,
                    onIntroductionClick = { introductionExpanded = true },
                    onAdd = onAdd,
                    onMessage = onMessage,
                    onMute = onMute,
                    onLeave = onLeave,
                    onInviteToGroup = if (isBot) onInviteToGroup else null
                )
            }
            bodyContent()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun LazyListScope.memberTabItems(
    cardColor: Color,
    members: List<GroupMember>,
    isLoadingMembers: Boolean,
    isLoadingMoreMembers: Boolean,
    hasMoreMembers: Boolean,
    memberKeyword: String,
    onMemberSearch: (String) -> Unit,
    onInviteFriends: () -> Unit,
    onOpenMember: (GroupMember) -> Unit,
    canManageMembers: Boolean,
    isGroupOwner: Boolean,
    onKickMember: (GroupMember) -> Unit,
    onGagMember: (GroupMember) -> Unit,
    onAdminToggle: (GroupMember) -> Unit
) {
    item(key = "members-search") {
        DetailCardSegment(cardColor = cardColor, isTop = true) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppSearchBar(
                    query = memberKeyword,
                    onQueryChange = onMemberSearch,
                    placeholder = "搜索成员",
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = onInviteFriends,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape
                ) {
                    Icon(AppIcons.Add, contentDescription = "邀请好友进群")
                }
            }
        }
    }
    when {
        isLoadingMembers && members.isEmpty() -> item(key = "members-loading") {
            DetailCardSegment(cardColor, isBottom = true, minHeight = 180.dp) { LoadingContent() }
        }
        members.isEmpty() -> item(key = "members-empty") {
            DetailCardSegment(cardColor, isBottom = true, minHeight = 180.dp) {
                EmptyContent("暂无可展示的成员")
            }
        }
        else -> {
            items(members, key = GroupMember::userId) { member ->
                val isLast = member == members.last() && !hasMoreMembers
                DetailCardSegment(cardColor, isBottom = isLast) {
                    MemberRow(
                        member = member,
                        canManage = canManageMembers && member.permissionLevel != 100,
                        canSetAdmin = isGroupOwner && member.permissionLevel != 100,
                        onClick = { onOpenMember(member) },
                        onKick = { onKickMember(member) },
                        onGag = { onGagMember(member) },
                        onAdminToggle = { onAdminToggle(member) }
                    )
                }
            }
            if (hasMoreMembers) item(key = "members-load-more") {
                DetailCardSegment(cardColor, isBottom = true) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoadingMoreMembers) {
                            AppLoadingIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.botTabItems(
    cardColor: Color,
    bots: List<BotItem>,
    isLoadingBots: Boolean,
    hasLoadedBots: Boolean,
    canManageBots: Boolean,
    onOpenBot: (BotItem) -> Unit,
    onRemoveBot: (BotItem) -> Unit,
    onBotPermission: (BotItem) -> Unit,
    onBotSettings: (BotItem) -> Unit
) {
    when {
        isLoadingBots && bots.isEmpty() -> item(key = "bots-loading") {
            DetailCardSegment(
                cardColor,
                isTop = true,
                isBottom = true,
                minHeight = 180.dp
            ) { LoadingContent() }
        }
        bots.isEmpty() && hasLoadedBots -> item(key = "bots-empty") {
            DetailCardSegment(
                cardColor,
                isTop = true,
                isBottom = true,
                minHeight = 180.dp
            ) { EmptyContent("暂无机器人") }
        }
        else -> {
            items(bots, key = BotItem::id) { bot ->
                val isFirst = bot == bots.first()
                val isLast = bot == bots.last()
                DetailCardSegment(cardColor, isBottom = isLast, isTop = isFirst) {
                    BotRow(
                        bot = bot,
                        canManage = canManageBots,
                        onClick = { onOpenBot(bot) },
                        onRemove = { onRemoveBot(bot) },
                        onPermission = { onBotPermission(bot) },
                        onSettings = { onBotSettings(bot) }
                    )
                }
            }
        }
    }
}

private fun LazyListScope.mediaTabItems(
    cardColor: Color,
    mediaRows: List<List<MessageItem>>,
    media: List<MessageItem>,
    detail: ConversationDetail,
    isLoadingHistory: Boolean,
    hasMoreHistory: Boolean,
    isTop: Boolean
) {
    when {
        isLoadingHistory && media.isEmpty() -> item(key = "media-loading") {
            DetailCardSegment(
                cardColor,
                isTop = isTop,
                isBottom = true,
                minHeight = 180.dp
            ) { LoadingContent() }
        }
        media.isEmpty() && !hasMoreHistory -> item(key = "media-empty") {
            DetailCardSegment(
                cardColor,
                isTop = isTop,
                isBottom = true,
                minHeight = 180.dp
            ) { EmptyContent("暂无媒体") }
        }
        else -> {
            items(
                mediaRows,
                key = { row -> row.joinToString(separator = ":") { it.msgId } }
            ) { row ->
                DetailCardSegment(
                    cardColor,
                    isTop = isTop && row == mediaRows.first(),
                    isBottom = row == mediaRows.last() && !hasMoreHistory
                ) {
                    MediaRow(
                        row = row,
                        media = media,
                        detail = detail,
                        hasBottomSpacing = row != mediaRows.last()
                    )
                }
            }
            if (hasMoreHistory) item(key = "media-load-more") {
                DetailCardSegment(cardColor, isBottom = true) {
                    AutoLoadingRow(isLoadingHistory)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun DetailHeader(
    detail: ConversationDetail,
    isCurrentUser: Boolean,
    isBot: Boolean,
    isAdded: Boolean?,
    isAdding: Boolean,
    isLeaving: Boolean,
    isChangingMute: Boolean,
    introductionExpanded: Boolean,
    titleFadeAlpha: Float,
    bigScreenMode: Boolean = false,
    onIntroductionClick: () -> Unit,
    onAdd: () -> Unit,
    onMessage: () -> Unit,
    onMute: () -> Unit,
    onLeave: () -> Unit,
    onInviteToGroup: (() -> Unit)? = null
) {
    val isGroup = detail.chatType == 2
    val headerAlpha = 1f - titleFadeAlpha
    val subtitleText = when {
        isGroup -> "${detail.memberCount ?: 0} 位成员"
        isBot -> "${detail.usageCount ?: 0} 人使用"
        else -> {
            val ip = detail.ipGeo?.takeIf { it.isNotBlank() }
            if (ip != null) "ID: ${detail.chatId}  IP:$ip" else "ID: ${detail.chatId}"
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (bigScreenMode) Modifier.padding(horizontal = 16.dp) else Modifier),
        horizontalAlignment = if (bigScreenMode) Alignment.Start else Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(4.dp))
        Avatar(
            url = detail.avatarUrl,
            size = if (bigScreenMode) 128.dp else 88.dp,
            canView = true,
            modifier = Modifier.alpha(headerAlpha)
        )
        Spacer(Modifier.height(10.dp))
        SelectionContainer {
            Column(
                horizontalAlignment = if (bigScreenMode) Alignment.Start else Alignment.CenterHorizontally
            ) {
                Text(
                    detail.remarkName?.takeIf { it.isNotBlank() } ?: detail.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = if (bigScreenMode) TextAlign.Start else TextAlign.Center,
                    modifier = Modifier.alpha(headerAlpha)
                )
                if (!detail.remarkName.isNullOrBlank() && detail.remarkName != detail.name) {
                    Text(
                        text = "昵称: ${detail.name}",
                        color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.alpha(headerAlpha)
                    )
                }
                Text(
                    text = subtitleText,
                    color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.alpha(headerAlpha)
                )
            }
        }

        if (!isBot && !isGroup && (detail.gender in 1..2 || detail.medals.isNotEmpty())) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (bigScreenMode) 0.dp else 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(
                    6.dp,
                    if (bigScreenMode) Alignment.Start else Alignment.CenterHorizontally
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val genderLabel = when (detail.gender) {
                    1 -> "男"
                    2 -> "女"
                    else -> null
                }
                if (genderLabel != null) {
                    val surface = MaterialTheme.colorScheme.onSurface
                    val genderContainer = when (detail.gender) {
                        1 -> Color(0xFF2196F3).copy(alpha = 0.2f)
                        2 -> Color(0xFFFF6B9A).copy(alpha = 0.2f)
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    }
                    val genderContent = when (detail.gender) {
                        1 -> lerp(surface, Color(0xFF2196F3), 0.5f)
                        2 -> lerp(surface, Color(0xFFFF6B9A), 0.5f)
                        else -> MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    TagCard(
                        text = genderLabel,
                        icon = if (detail.gender == 1) AppIcons.Boy else AppIcons.Girl,
                        containerColor = genderContainer,
                        contentColor = genderContent
                    )
                }
                detail.medals
                    .sortedBy { it.sort }
                    .forEach { medal -> TagCard(text = medal.name) }
            }
        }

        if (!bigScreenMode) {
            DetailActionsAndInfo(
                detail = detail,
                isCurrentUser = isCurrentUser,
                isBot = isBot,
                isAdded = isAdded,
                isAdding = isAdding,
                isLeaving = isLeaving,
                isChangingMute = isChangingMute,
                introductionExpanded = introductionExpanded,
                bigScreenMode = bigScreenMode,
                onIntroductionClick = onIntroductionClick,
                onAdd = onAdd,
                onMessage = onMessage,
                onMute = onMute,
                onLeave = onLeave,
                onInviteToGroup = onInviteToGroup
            )
        }
    }
}

@Composable
private fun DetailActionsAndInfo(
    detail: ConversationDetail,
    isCurrentUser: Boolean,
    isBot: Boolean,
    isAdded: Boolean?,
    isAdding: Boolean,
    isLeaving: Boolean,
    isChangingMute: Boolean,
    introductionExpanded: Boolean,
    bigScreenMode: Boolean,
    onIntroductionClick: () -> Unit,
    onAdd: () -> Unit,
    onMessage: () -> Unit,
    onMute: () -> Unit,
    onLeave: () -> Unit,
    onInviteToGroup: (() -> Unit)?
) {
    val isGroup = detail.chatType == 2
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (bigScreenMode) Alignment.Start else Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        when {
            isCurrentUser -> TelegramAction(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                icon = AppIcons.ChatBubble,
                label = "消息",
                onClick = onMessage
            )
            isAdded == true -> Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelegramAction(Modifier.weight(1f), AppIcons.ChatBubble, "消息", onMessage)
                TelegramAction(
                    Modifier.weight(1f),
                    if (detail.doNotDisturb) AppIcons.NotificationsOff else AppIcons.Notifications,
                    if (detail.doNotDisturb) "取消静音" else "静音",
                    onMute,
                    isChangingMute
                )
                if (isBot && onInviteToGroup != null) {
                    TelegramAction(
                        Modifier.weight(1f),
                        AppIcons.Group,
                        "添加到群",
                        onClick = onInviteToGroup
                    )
                }
                TelegramAction(
                    Modifier.weight(1f),
                    if (isGroup) AppIcons.Logout else AppIcons.Delete,
                    if (isGroup) "退出" else "删除",
                    onLeave,
                    isLeaving,
                    isDanger = true
                )
            }
            else -> TelegramAction(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                icon = AppIcons.PersonAdd,
                label = if (isGroup) "加入群聊" else "添加好友",
                onClick = onAdd,
                loading = isAdding
            )
        }

        if (isGroup) {
            Spacer(Modifier.height(8.dp))
            Column {
                GroupIdentityInfo(detail)
            }
        }

        if (detail.introduction.isNotBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clickable(onClick = onIntroductionClick),
                shape = RoundedCornerShape(18.dp),
                color = detailGlassColor(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                IntroductionContent(
                    introduction = detail.introduction,
                    expanded = introductionExpanded,
                    onExpand = onIntroductionClick
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun DetailInfoCard(
    detail: ConversationDetail,
    isBot: Boolean,
    canEditRemark: Boolean = false,
    onEditRemark: () -> Unit = {},
    createdBoards: List<BaItem>,
    createdBoardsExpanded: Boolean,
    onCreatedBoardsClick: () -> Unit,
    isLoadingCreatedBoards: Boolean,
    hasLoadedCreatedBoards: Boolean,
    onOpenBoard: (BaItem) -> Unit,
    createdStickerPacks: List<StickerDirectoryPack> = emptyList(),
    createdStickerPackCovers: Map<Long, String> = emptyMap(),
    createdStickersExpanded: Boolean = false,
    onCreatedStickersClick: () -> Unit = {},
    isLoadingCreatedStickerPacks: Boolean = false,
    hasLoadedCreatedStickerPacks: Boolean = false,
    onOpenStickerPack: (StickerDirectoryPack) -> Unit = {}
) {
    DetailCardSegment(cardColor = MaterialTheme.colorScheme.surfaceContainerHigh, isTop = true) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(
                text = "详情信息",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
            if (isBot) {
                UserInfoRow("机器人 ID", detail.chatId)
                val context = LocalContext.current
                val creatorId = detail.createBy?.takeIf { it.isNotBlank() }
                UserInfoRow(
                    label = "创建者 ID",
                    value = creatorId ?: "未知",
                    onClick = creatorId?.let { id ->
                        { ConversationDetailActivity.start(context, chatId = id, chatType = 1) }
                    }
                )
                UserInfoRow("创建时间", detail.createTime?.let(::formatBotCreateTime) ?: "未知")
                UserInfoRow("限制进群", if (detail.groupLimit) "是" else "否")
            } else {
                if (canEditRemark || !detail.remarkName.isNullOrBlank()) {
                    UserInfoRow(
                        label = "好友备注",
                        value = detail.remarkName?.takeIf { it.isNotBlank() } ?: "未设置",
                        onClick = onEditRemark.takeIf { canEditRemark },
                        trailingIcon = AppIcons.Edit.takeIf { canEditRemark }
                    )
                }
                detail.remarkPhone?.takeIf { it.isNotBlank() }?.let { phone ->
                    UserInfoRow(
                        label = "备注电话",
                        value = phone,
                        onClick = onEditRemark.takeIf { canEditRemark }
                    )
                }
                detail.extraRemarks.forEach { extra ->
                    if (extra.key.isNotBlank() || extra.value.isNotBlank()) {
                        UserInfoRow(
                            label = extra.key.ifBlank { "备注" },
                            value = extra.value.ifBlank { "—" },
                            onClick = onEditRemark.takeIf { canEditRemark }
                        )
                    }
                }
                val locationText = listOfNotNull(
                    detail.city?.takeIf { it.isNotBlank() },
                    detail.district?.takeIf { it.isNotBlank() },
                    detail.address?.takeIf { it.isNotBlank() }
                ).joinToString(" ")
                if (locationText.isNotBlank()) {
                    UserInfoRow("地区", locationText)
                }
                detail.birthday?.takeIf { it > 0L }?.let { birthdayTs ->
                    val millis = if (birthdayTs < 10_000_000_000L) birthdayTs * 1000L else birthdayTs
                    val dateStr = runCatching {
                        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
                    }.getOrNull()
                    if (!dateStr.isNullOrBlank()) {
                        UserInfoRow("生日", dateStr)
                    }
                }
                detail.lastActiveTime?.takeIf { it.isNotBlank() }?.let { activeTime ->
                    UserInfoRow("最近活跃", activeTime)
                }
                UserInfoRow("在线天数", detail.onlineDay?.let { "$it 天" } ?: "未知")
                UserInfoRow("连续在线", detail.continuousOnlineDay?.let { "$it 天" } ?: "未知")
                UserInfoRow("注册时间", detail.registerTime ?: "未知")
                if (detail.isVip && detail.vipExpiredTime != null && detail.vipExpiredTime > 0L) {
                    val millis = if (detail.vipExpiredTime < 10_000_000_000L) detail.vipExpiredTime * 1000L else detail.vipExpiredTime
                    val expStr = runCatching {
                        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(millis))
                    }.getOrNull()
                    if (!expStr.isNullOrBlank()) {
                        UserInfoRow("会员到期", expStr)
                    }
                }
                detail.banTime?.takeIf { it > 0L }?.let { banTs ->
                    val millis = if (banTs < 10_000_000_000L) banTs * 1000L else banTs
                    if (millis > System.currentTimeMillis()) {
                        val banStr = runCatching {
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
                        }.getOrDefault("封禁中")
                        UserInfoRow("账号状态", "封禁至 $banStr")
                    }
                }
                UserInfoRow(
                    label = "创建的板块",
                    value = when {
                        isLoadingCreatedBoards -> "加载中"
                        createdBoards.isEmpty() && hasLoadedCreatedBoards -> "无"
                        hasLoadedCreatedBoards -> "${createdBoards.size} 个"
                        else -> "加载失败"
                    },
                    onClick = onCreatedBoardsClick.takeIf { createdBoards.isNotEmpty() },
                    trailingIcon = if (createdBoards.isNotEmpty()) {
                        if (createdBoardsExpanded) AppIcons.KeyboardArrowUp else AppIcons.KeyboardArrowDown
                    } else {
                        null
                    }
                )
                AnimatedVisibility(
                    visible = createdBoardsExpanded,
                    enter = expandVertically(animationSpec = tween(180)) + fadeIn(animationSpec = tween(180)),
                    exit = shrinkVertically(animationSpec = tween(140)) + fadeOut(animationSpec = tween(140))
                ) {
                    when {
                        isLoadingCreatedBoards -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                        createdBoards.isEmpty() -> Text(
                            text = if (hasLoadedCreatedBoards) "暂无创建的板块" else "加载失败，点击重试",
                            color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                        )
                        else -> Column {
                            createdBoards.forEach { board ->
                                CreatedBoardRow(board, onClick = { onOpenBoard(board) })
                            }
                        }
                    }
                }
                UserInfoRow(
                    label = "创建的表情包",
                    value = when {
                        isLoadingCreatedStickerPacks -> "加载中"
                        createdStickerPacks.isEmpty() && hasLoadedCreatedStickerPacks -> "无"
                        hasLoadedCreatedStickerPacks -> "${createdStickerPacks.size} 个"
                        else -> "暂无"
                    },
                    onClick = onCreatedStickersClick.takeIf { createdStickerPacks.isNotEmpty() },
                    trailingIcon = if (createdStickerPacks.isNotEmpty()) {
                        if (createdStickersExpanded) AppIcons.KeyboardArrowUp else AppIcons.KeyboardArrowDown
                    } else {
                        null
                    }
                )
                AnimatedVisibility(
                    visible = createdStickersExpanded,
                    enter = expandVertically(animationSpec = tween(180)) + fadeIn(animationSpec = tween(180)),
                    exit = shrinkVertically(animationSpec = tween(140)) + fadeOut(animationSpec = tween(140))
                ) {
                    when {
                        isLoadingCreatedStickerPacks -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                        createdStickerPacks.isEmpty() -> Text(
                            text = "暂无创建的表情包",
                            color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
                        )
                        else -> Column {
                            createdStickerPacks.forEach { pack ->
                                CreatedStickerPackRow(
                                    pack = pack,
                                    coverUrl = createdStickerPackCovers[pack.id],
                                    onClick = { onOpenStickerPack(pack) }
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            Text(
                text = "媒体",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareLinkSheet(
    shareState: ShareLinkDialogState,
    chatId: String,
    chatAvatar: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onShareCard: () -> Unit
) {
    if (!shareState.isOpen) return
    val context = LocalContext.current
    val activity = context as? Activity ?: return
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    var qrBitmap by remember(shareState.url) { mutableStateOf<Bitmap?>(null) }
    var pendingSaveQr by remember { mutableStateOf(false) }
    var frameView by remember { mutableStateOf<View?>(null) }
    val qrForegroundColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val qrBackgroundColor = MaterialTheme.colorScheme.surface.toArgb()
    val shareImageLoader = remember(context) {
        Coil.imageLoader(context).newBuilder()
            .memoryCache(null)
            .allowHardware(false)
            .crossfade(false)
            .build()
    }
    DisposableEffect(shareImageLoader) {
        onDispose { shareImageLoader.shutdown() }
    }

    LaunchedEffect(shareState.url, qrForegroundColor, qrBackgroundColor) {
        val url = shareState.url
        qrBitmap = if (url.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                QrCodeGenerator.generate(
                    content = url,
                    foregroundColor = qrForegroundColor,
                    backgroundColor = qrBackgroundColor
                )
            }
        }
    }

    val saveQrBitmap: (Bitmap) -> Unit = { bitmap ->
        scope.launch {
            val frameBitmap = withContext(Dispatchers.Main) {
                val view = frameView
                if (view == null || view.width <= 0 || view.height <= 0) {
                    null
                } else {
                    createBitmap(view.width, view.height).also { captured ->
                        view.draw(Canvas(captured))
                    }
                }
            }
            if (frameBitmap == null) {
                Toast.makeText(context, "分享图片尚未准备好", Toast.LENGTH_SHORT).show()
                return@launch
            }
            try {
                saveBitmapToGallery(
                    context = context,
                    bitmap = frameBitmap,
                    filenamePrefix = "share_qr",
                    successMessage = "图片已保存到相册"
                )
            } finally {
                frameBitmap.recycle()
            }
        }
    }

    val qrPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val bitmap = qrBitmap
        if (granted && pendingSaveQr && bitmap != null) {
            saveQrBitmap(bitmap)
        } else if (pendingSaveQr) {
            Toast.makeText(context, "需要存储权限才能保存图片", Toast.LENGTH_SHORT).show()
        }
        pendingSaveQr = false
    }

    val requestSaveQr: () -> Unit = {
        val bitmap = qrBitmap
        if (bitmap != null) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (requiresLegacyWritePermission(Build.VERSION.SDK_INT, granted)) {
                pendingSaveQr = true
                qrPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveQrBitmap(bitmap)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "分享会话",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = shareState.chatName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            when {
                shareState.isLoading -> {
                    AppLoadingIndicator(Modifier.size(40.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "正在创建分享链接…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                shareState.error != null -> {
                    Icon(
                        AppIcons.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = shareState.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) { Text("关闭") }
                        Button(
                            onClick = onRetry,
                            modifier = Modifier.weight(1f)
                        ) { Text("重试") }
                    }
                }
                else -> {
                    AndroidView(
                        factory = {
                            ComposeView(activity).apply {
                                setContent {
                                    CompositionLocalProvider(
                                        LocalImageLoader provides shareImageLoader
                                    ) {
                                        MurexideTheme {
                                            ShareQrFrame(
                                                chatName = shareState.chatName,
                                                chatId = chatId,
                                                chatAvatar = chatAvatar,
                                                qrBitmap = qrBitmap
                                            )
                                        }
                                    }
                                }
                                frameView = this
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(20.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = requestSaveQr,
                            enabled = qrBitmap != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(AppIcons.SaveAlt, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("保存图片")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(
                                            ClipData.newPlainText(
                                                "分享链接",
                                                shareState.url
                                            )
                                        )
                                    )
                                    Toast.makeText(context, "链接已复制", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(AppIcons.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("复制链接")
                        }
                        OutlinedButton(
                            onClick = onShareCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(AppIcons.Share, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("直接分享")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareQrFrame(
    chatName: String,
    chatId: String,
    chatAvatar: String,
    qrBitmap: Bitmap?
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Avatar(url = chatAvatar, size = 48.dp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            Text(
                text = chatName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (chatId.isNotBlank()) {
                Text(
                    text = "ID:$chatId",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            Box(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "会话分享二维码",
                        modifier = Modifier.size(200.dp)
                    )
                } else {
                    AppLoadingIndicator(Modifier.size(40.dp), strokeWidth = 3.dp)
                }
            }
            Row(
                modifier = Modifier.padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "由 Murexide 生成",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                )
            }
        }
    }
}

@Composable
private fun TagCard(
    text: String,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

private fun formatBotCreateTime(timestampSeconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timestampSeconds * 1000L))

@Composable
private fun UserInfoRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    trailingIcon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        SelectionContainer {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
        trailingIcon?.let {
            Spacer(Modifier.width(4.dp))
            Icon(
                it,
                contentDescription = null,
                tint = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
    }
}

@Composable
private fun CreatedBoardRow(board: BaItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(url = board.avatar, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = board.name.ifBlank { "未命名板块" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CreatedStickerPackRow(
    pack: StickerDirectoryPack,
    coverUrl: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val resolvedUrl = remember(coverUrl) {
        coverUrl?.takeIf { it.isNotBlank() }?.let { resolveStickerUrl(it) }
    }
    val imageRequest = remember(resolvedUrl) {
        resolvedUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .apply {
                    if (url.contains("jwznb.com")) {
                        setHeader("Referer", "https://myapp.jwznb.com")
                    }
                }
                .crossfade(true)
                .build()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = pack.name.ifBlank { "表情包封面" },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Icon(
                    imageVector = AppIcons.Mood,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pack.name.ifBlank { "未命名表情包" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "#${pack.id} · ${pack.stickerCount} 个表情",
                style = MaterialTheme.typography.labelSmall,
                color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.size(18.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupIdentityInfo(detail: ConversationDetail) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copyValue: (String, String) -> Unit = { label, value ->
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, value)))
            Toast.makeText(context, "${label}已复制", Toast.LENGTH_SHORT).show()
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(18.dp),
        color = detailGlassColor(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GroupIdentityColumn(
                label = "群 ID",
                value = detail.chatId,
                onLongClick = { copyValue("群 ID", detail.chatId) },
                modifier = Modifier.weight(1f)
            )
            detail.groupCode?.takeIf { it.isNotBlank() }?.let { groupCode ->
                VerticalDivider(
                    modifier = Modifier.height(44.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                GroupIdentityColumn(
                    label = "群口令",
                    value = groupCode,
                    onLongClick = { copyValue("群口令", groupCode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupIdentityColumn(
    label: String,
    value: String,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
        )
        GroupIdentityText(
            value = value,
            onLongClick = onLongClick
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupIdentityText(
    value: String,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier
            .combinedClickable(onClick = {}, onLongClick = onLongClick)
            .padding(vertical = 4.dp)
    )
}

@Composable
private fun IntroductionContent(
    introduction: String,
    expanded: Boolean,
    onExpand: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    var hasOverflow by remember(introduction) { mutableStateOf(false) }
    Column(Modifier.padding(14.dp).animateContentSize()) {
        SelectionContainer {
            Text(
                text = introduction,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Clip,
                onTextLayout = { hasOverflow = it.hasVisualOverflow }
            )
        }
        Spacer(Modifier.height(6.dp))
        if (!expanded && hasOverflow) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onExpand),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    "更多",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "简介",
                style = MaterialTheme.typography.labelMedium,
                color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
            )
            Spacer(Modifier.weight(1f))
            IconButton(
                modifier = Modifier.size(16.dp),
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("简介", introduction))
                        )
                        Toast.makeText(context, "简介已复制", Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Icon(AppIcons.ContentCopy, contentDescription = null)
            }
        }
    }
}

@Composable
private fun TelegramAction(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    loading: Boolean = false,
    isDanger: Boolean = false,
    enabled: Boolean = true
) {
    val actionColor = when {
        isDanger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            Modifier.fillMaxSize().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (loading) AppLoadingIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, modifier = Modifier.size(24.dp), tint = actionColor)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled && !isDanger) {
                    resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurface)
                } else {
                    actionColor
                }
            )
        }
    }
}

@Composable
private fun MemberRow(
    member: GroupMember,
    canManage: Boolean,
    canSetAdmin: Boolean,
    onClick: () -> Unit,
    onKick: () -> Unit,
    onGag: () -> Unit,
    onAdminToggle: () -> Unit
) {
    var expanded by remember(member.userId) { mutableStateOf(false) }
    ListItem(
        onClick = onClick,
        leadingContent = { Avatar(url = member.avatarUrl, size = 46.dp) },
        trailingContent = {
            if (canManage) {
                Box {
                    IconButton(
                        onClick = { expanded = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(AppIcons.MoreVert, contentDescription = "更多")
                    }
                    ExpressiveDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        if (canSetAdmin) {
                            DropdownMenuItem(
                                text = { Text(if (member.permissionLevel == 2) "取消管理员" else "设置管理员") },
                                onClick = { expanded = false; onAdminToggle() },
                                leadingIcon = { Icon(AppIcons.AdminPanelSettings, null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(if (member.isGag) "取消禁言" else "禁言") },
                            onClick = { expanded = false; onGag() },
                            leadingIcon = { Icon(AppIcons.MicOff, null) }
                        )
                        DropdownMenuItem(
                            text = { Text("踢出群聊", color = MaterialTheme.colorScheme.error) },
                            onClick = { expanded = false; onKick() },
                            leadingIcon = {
                                Icon(
                                    AppIcons.PersonRemove,
                                    null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    member.name,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                when (member.permissionLevel) {
                    100 -> MemberRoleBadge("群主")
                    2 -> MemberRoleBadge("管理员")
                }
            }
            Text(
                when {
                    member.permissionLevel == 100 -> "群主"
                    member.permissionLevel >= 2 -> "管理员"
                    member.isGag -> "已禁言"
                    else -> "成员"
                },
                style = MaterialTheme.typography.bodySmall,
                color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
    }
}

@Composable
private fun BotRow(
    bot: BotItem,
    canManage: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onPermission: () -> Unit,
    onSettings: () -> Unit
) {
    var expanded by remember(bot.id) { mutableStateOf(false) }
    ListItem(
        onClick = onClick,
        leadingContent = { Avatar(url = bot.avatarUrl, size = 46.dp) },
        trailingContent = {
            if (canManage) {
                Box {
                    IconButton(
                        onClick = { expanded = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(AppIcons.MoreVert, contentDescription = "更多")
                    }
                    ExpressiveDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text("设置机器人权限") },
                            onClick = { expanded = false; onPermission() },
                            leadingIcon = { Icon(AppIcons.Settings, null) }
                        )
                        DropdownMenuItem(
                            text = { Text("机器人设置") },
                            onClick = { expanded = false; onSettings() },
                            leadingIcon = { Icon(AppIcons.Tune, null) }
                        )
                        DropdownMenuItem(
                            text = { Text("移除机器人", color = MaterialTheme.colorScheme.error) },
                            onClick = { expanded = false; onRemove() },
                            leadingIcon = {
                                Icon(
                                    AppIcons.Delete,
                                    null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                bot.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (bot.introduction.isNotBlank()) {
                Text(
                    bot.introduction,
                    style = MaterialTheme.typography.bodySmall,
                    color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MemberRoleBadge(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MediaRow(
    row: List<MessageItem>,
    media: List<MessageItem>,
    detail: ConversationDetail,
    hasBottomSpacing: Boolean
) {
    val context = LocalContext.current
    val spacing = 2.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (hasBottomSpacing) spacing else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        row.forEach { message ->
            val url =
                if (message.contentType == MessageItem.CONTENT_TYPE_VIDEO) message.videoUrl else message.imageUrl
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clickable {
                        val items = media.map { item ->
                            if (item.contentType == MessageItem.CONTENT_TYPE_VIDEO) {
                                videoMediaItem(
                                    url = item.videoUrl.orEmpty(),
                                    messageId = item.msgId,
                                    sequence = item.msgSeq
                                )
                            } else imageMediaItem(
                                url = item.imageUrl.orEmpty(),
                                messageId = item.msgId,
                                sequence = item.msgSeq
                            )
                        }
                        showMediaViewer(
                            context = context,
                            items = items,
                            initialIndex = media.indexOfFirst { it.msgId == message.msgId },
                            pagination = MediaViewerPagination(detail.chatId, detail.chatType)
                        )
                    }
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "媒体",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (message.contentType == MessageItem.CONTENT_TYPE_VIDEO) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .background(Color.Black.copy(alpha = 0.68f), RectangleShape)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.PlayArrow,
                            contentDescription = "视频",
                            modifier = Modifier.size(14.dp),
                            tint = Color.White
                        )
                        formatVideoDuration(message.videoTime)?.let { duration ->
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = duration,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
        repeat(3 - row.size) {
            Spacer(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
            )
        }
    }
}

@Composable
private fun DetailCardSegment(
    cardColor: Color,
    isTop: Boolean = false,
    isBottom: Boolean = false,
    minHeight: androidx.compose.ui.unit.Dp? = null,
    content: @Composable () -> Unit
) {
    val shape = when {
        isTop -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        isBottom -> RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RectangleShape
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = shape,
        color = detailGlassColor(cardColor)
    ) {
        if (minHeight == null) {
            Column { content() }
        } else {
            Box(
                modifier = Modifier.height(minHeight),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }
}

@Composable
private fun AutoLoadingRow(loading: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            AppLoadingIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        } else {
            Text(
                "继续下滑加载更多",
                color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
    }
}

@Composable
private fun LoadingContent() =
    Box(Modifier.fillMaxSize(), Alignment.Center) { AppLoadingIndicator() }

@Composable
private fun EmptyContent(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    EmptyPlaceholder(
        icon = AppIcons.Info,
        title = text
    )
}

@Composable
private fun BotManagementDialogs(
    removeBotTarget: BotItem?,
    showRemoveBotConfirm: Boolean,
    permissionTarget: BotItem?,
    showPermissionDialog: Boolean,
    permission: GroupBotPermission,
    isLoadingPermission: Boolean,
    isSavingPermission: Boolean,
    onDismiss: () -> Unit,
    onConfirmRemove: () -> Unit,
    onPermissionChange: (GroupBotPermission) -> Unit,
    onSavePermission: () -> Unit
) {
    if (showRemoveBotConfirm) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("移除机器人") },
            text = { Text("确定要将 ${removeBotTarget?.name ?: "该机器人"} 移出本群吗？") },
            confirmButton = {
                TextButton(onClick = onConfirmRemove) {
                    Text("移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
        )
    }
    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSavingPermission) onDismiss() },
            title = { Text("${permissionTarget?.name ?: "机器人"} 的权限") },
            text = {
                if (isLoadingPermission) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) { AppLoadingIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        permission.items.forEach { item ->
                            BotPermissionSwitchRow(
                                label = item.name.ifBlank { item.key },
                                description = item.description,
                                checked = item.enabled,
                                enabled = !isSavingPermission,
                                onCheckedChange = { checked ->
                                    onPermissionChange(permission.withEnabled(item.key, checked))
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isLoadingPermission && !isSavingPermission,
                    onClick = onSavePermission
                ) {
                    if (isSavingPermission) {
                        AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("保存")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !isSavingPermission, onClick = onDismiss) { Text("取消") }
            }
        )
    }
}

@Composable
private fun BotPermissionSwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium
            )
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = resolvedLiquidGlassContentColor(MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        StyledSwitch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun BotSettingsDialog(
    target: BotItem?,
    showDialog: Boolean,
    items: List<BotUserSettingsItem>,
    isLoading: Boolean,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    if (!showDialog) return
    val textValues = remember(target?.id, items) {
        mutableStateMapOf<String, String>().apply { items.forEach { put(it.id, it.value) } }
    }
    val switchValues = remember(target?.id, items) {
        mutableStateMapOf<String, Boolean>().apply {
            items.forEach { put(it.id, it.value == "1" || it.value.equals("true", ignoreCase = true)) }
        }
    }
    val selectedIndices = remember(target?.id, items) {
        mutableStateMapOf<String, Int>().apply { items.forEach { put(it.id, it.selectIndex) } }
    }
    val checkboxValues = remember(target?.id, items) {
        mutableStateMapOf<String, Set<Int>>().apply {
            items.forEach { item -> put(item.id, item.selectStatus.indices.filter { item.selectStatus[it] }.toSet()) }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("${target?.name ?: "机器人"} 设置") },
        text = {
            when {
                isLoading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    Alignment.Center
                ) {
                    AppLoadingIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                }
                items.isEmpty() -> Text("该机器人暂无需要设置的项")
                else -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items.forEach { item ->
                        BotSettingsFieldView(
                            item = item,
                            textValues = textValues,
                            switchValues = switchValues,
                            selectedIndices = selectedIndices,
                            checkboxValues = checkboxValues,
                            enabled = !isSaving
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isLoading && !isSaving && items.any { it.type in BotSettingsFieldType.ALL },
                onClick = {
                    onSave(buildBotSettingsOutput(items, textValues, switchValues, selectedIndices, checkboxValues))
                }
            ) {
                if (isSaving) {
                    AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("保存")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun BotSettingsFieldView(
    item: BotUserSettingsItem,
    textValues: MutableMap<String, String>,
    switchValues: MutableMap<String, Boolean>,
    selectedIndices: MutableMap<String, Int>,
    checkboxValues: MutableMap<String, Set<Int>>,
    enabled: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        when (item.type) {
            BotSettingsFieldType.SWITCH -> {
                val checked = switchValues[item.id] ?: false
                StyledSwitch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = { switchValues[item.id] = it }
                )
            }
            BotSettingsFieldType.RADIO, BotSettingsFieldType.SELECT -> {
                if (item.options.isEmpty()) {
                    NoOptionsHint()
                } else {
                    val selected = selectedIndices[item.id] ?: -1
                    item.options.forEachIndexed { index, option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) { selectedIndices[item.id] = index }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected == index,
                                enabled = enabled,
                                onClick = { selectedIndices[item.id] = index }
                            )
                            Text(option, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            BotSettingsFieldType.CHECKBOX -> {
                if (item.options.isEmpty()) {
                    NoOptionsHint()
                } else {
                    val current = checkboxValues[item.id] ?: emptySet()
                    item.options.forEachIndexed { index, option ->
                        val checked = index in current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) {
                                    checkboxValues[item.id] =
                                        if (checked) current - index else current + index
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                enabled = enabled,
                                onCheckedChange = { isChecked ->
                                    checkboxValues[item.id] =
                                        if (isChecked) current + index else current - index
                                }
                            )
                            Text(option, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            BotSettingsFieldType.INPUT, BotSettingsFieldType.TEXTAREA -> {
                AppOutlinedTextField(
                    value = textValues[item.id] ?: "",
                    onValueChange = { textValues[item.id] = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    singleLine = item.type != BotSettingsFieldType.TEXTAREA,
                    minLines = if (item.type == BotSettingsFieldType.TEXTAREA) 3 else 1,
                    placeholder = if (item.placeholder.isBlank()) null else ({ Text(item.placeholder) })
                )
            }
            else -> Text("暂不支持此设置类型")
        }
    }
}

@Composable
private fun NoOptionsHint() {
    Text(
        text = "无选项",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun buildBotSettingsOutput(
    items: List<BotUserSettingsItem>,
    textValues: Map<String, String>,
    switchValues: Map<String, Boolean>,
    selectedIndices: Map<String, Int>,
    checkboxValues: Map<String, Set<Int>>
): String = buildJsonObject {
    items.filter { it.type in BotSettingsFieldType.ALL }.forEach { item ->
        put(item.id, buildJsonObject {
            put("id", item.id)
            put("type", item.type)
            put("label", item.title)
            when (item.type) {
                BotSettingsFieldType.SWITCH -> put("value", switchValues.getValue(item.id))
                BotSettingsFieldType.RADIO, BotSettingsFieldType.SELECT -> {
                    val index = selectedIndices.getValue(item.id)
                    put("selectIndex", index)
                    put("selectValue", item.options.getOrNull(index) ?: item.selectValue)
                }
                BotSettingsFieldType.CHECKBOX -> {
                    val checked = checkboxValues.getValue(item.id)
                    put("selectStatus", JsonArray(item.options.indices.map { JsonPrimitive(it in checked) }))
                    put("selectValues", JsonArray(emptyList()))
                }
                else -> put("value", textValues.getValue(item.id))
            }
        })
    }
}.toString()
