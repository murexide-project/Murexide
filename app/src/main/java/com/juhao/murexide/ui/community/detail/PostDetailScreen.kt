package com.juhao.murexide.ui.community.detail

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.*

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juhao.murexide.data.*
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.ConversationRepository
import com.juhao.murexide.ui.chat.ChatActivity
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import com.juhao.murexide.ui.community.ba.BaDetailActivity
import com.juhao.murexide.ui.community.ba.CreatePostActivity
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.theme.LocalLiquidGlassBlur
import com.juhao.murexide.ui.theme.LocalLiquidGlassEnabled
import com.juhao.murexide.ui.theme.liquidglass.glassControl
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.ui.theme.UiCache
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.emptyBackdrop

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PostDetailScreen(
    modifier: Modifier = Modifier,
    onBackClick: () -> Unit,
    viewModel: PostDetailViewModel,
    bigScreenMode: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    
    var showShareSheet by remember { mutableStateOf(false) }
    val isSharing by viewModel.isSharing.collectAsStateWithLifecycle()

    var showMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showInputSheet by remember { mutableStateOf(false) }
    var replyToComment by remember { mutableStateOf<CommentItem?>(null) }
    var replyRootId by remember { mutableStateOf(0) }
    var showRewardPostDialog by remember { mutableStateOf(false) }
    var rewardCommentTarget by remember { mutableStateOf<CommentItem?>(null) }
    var deleteCommentTarget by remember { mutableStateOf<CommentItem?>(null) }

    LaunchedEffect(uiState.commentError) {
        uiState.commentError?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearCommentError()
        }
    }

    val editLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.refreshDetail()
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && uiState.hasMoreComments && !uiState.isLoadingComments) {
            viewModel.loadMoreComments()
        }
    }

    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) {
            onBackClick()
        }
    }

    val hazeState = remember { HazeState() }
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val themeColor by UiState.themeColor
    val topBarBackgroundColor = if (themeColor == "WHITE") {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val liquidBackdrop = if (liquidGlassEnabled) {
        rememberLayerBackdrop {
            drawRect(topBarBackgroundColor)
            drawContent()
        }
    } else {
        null
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("确认删除") },
            text = { Text("确定要删除此文章吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePost()
                        showDeleteDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
    
    if (showShareSheet) {
        PostShareSheet(
            isSharing = isSharing,
            onDismiss = { if (!isSharing) showShareSheet = false },
            onShare = { targets ->
                viewModel.sharePost(targets) { success, error ->
                    if (success) {
                        showShareSheet = false
                        Toast.makeText(context, "已分享", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, error ?: "分享失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showInputSheet) {
        CommentInputSheet(
            replyTo = replyToComment,
            onDismiss = {
                if (!uiState.isSendingComment) {
                    showInputSheet = false
                    replyToComment = null
                    replyRootId = 0
                }
            },
            liquidGlassEnabled = liquidGlassEnabled,
            isSending = uiState.isSendingComment,
            onSend = { text ->
                val target = replyToComment
                val parentId = if (target == null) 0 else replyRootId
                val content = if (target != null && target.id != parentId) {
                    "回复 @[${target.senderId}:${target.senderNickname}]：$text"
                } else {
                    text
                }
                viewModel.submitComment(content, commentId = parentId) { success ->
                    if (success) {
                        showInputSheet = false
                        replyToComment = null
                        Toast.makeText(context, "评论成功", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "评论失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showRewardPostDialog && uiState.post != null) {
        RewardDialog(
            title = "打赏文章",
            target = uiState.post?.title.orEmpty(),
            isSending = uiState.isRewarding,
            onDismiss = { if (!uiState.isRewarding) showRewardPostDialog = false },
            onConfirm = { amount ->
                viewModel.rewardPost(amount) { success, error ->
                    if (success) {
                        showRewardPostDialog = false
                        Toast.makeText(context, "打赏成功", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, error ?: "打赏失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    rewardCommentTarget?.let { target ->
        RewardDialog(
            title = "打赏评论",
            target = "打赏 @${target.senderNickname} 的评论",
            isSending = uiState.isRewarding,
            onDismiss = { if (!uiState.isRewarding) rewardCommentTarget = null },
            onConfirm = { amount ->
                viewModel.rewardComment(target.id, amount) { success, error ->
                    if (success) {
                        rewardCommentTarget = null
                        Toast.makeText(context, "打赏成功", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, error ?: "打赏失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    deleteCommentTarget?.let { target ->
        val isDeleting = target.id in uiState.deletingCommentIds
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deleteCommentTarget = null },
            title = { Text("删除评论") },
            text = { Text("确定要删除这条评论吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = {
                        viewModel.deleteComment(target.id) { success, error ->
                            if (success) {
                                deleteCommentTarget = null
                                Toast.makeText(context, "评论已删除", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, error ?: "删除失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(if (isDeleting) "删除中…" else "删除")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = { deleteCommentTarget = null }
                ) {
                    Text("取消")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            FloatingTopBar(
                hazeState = hazeState,
                liquidBackdrop = liquidBackdrop,
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
                    }
                },
                avatar = {
                    uiState.post?.let { post ->
                        Avatar(url = post.senderAvatar, alwaysCircle = true, size = 40.dp)
                    }
                },
                title = {
                    uiState.post?.let { post ->
                        Column {
                            Text(
                                post.senderNickname,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                post.createTimeText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                },
                onTitleClick = {
                    uiState.post?.let { post ->
                        ConversationDetailActivity.start(
                            context = context,
                            chatId = post.senderId,
                            chatType = 1,
                            chatName = post.senderNickname,
                            chatAvatar = post.senderAvatar
                        )
                    }
                },
                actions = {
                    Box {
                        ExpressiveDropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("复制原文") },
                                onClick = {
                                    showMenu = false
                                    val content = uiState.post?.content ?: ""
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("post", content))
                                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                                },
                                leadingIcon = {
                                    Icon(AppIcons.ContentCopy, contentDescription = null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("分享") },
                                onClick = {
                                    showMenu = false
                                    showShareSheet = true
                                },
                                leadingIcon = {
                                    Icon(AppIcons.Share, contentDescription = null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("复制链接") },
                                onClick = {
                                    showMenu = false
                                    val id = uiState.post?.id ?: return@DropdownMenuItem
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("post_link", "yunhu://post-detail?id=$id")
                                    )
                                    Toast.makeText(context, "链接已复制", Toast.LENGTH_SHORT).show()
                                },
                                leadingIcon = {
                                    Icon(AppIcons.Link, contentDescription = null)
                                }
                            )
                            if (uiState.isBaManager) {
                                val isPinned = (uiState.post?.isSticky ?: 0L) > 0L
                                DropdownMenuItem(
                                    text = { Text(if (isPinned) "取消置顶" else "置顶文章") },
                                    onClick = {
                                        showMenu = false
                                        viewModel.toggleSticky { success, error ->
                                            Toast.makeText(
                                                context,
                                                if (success) {
                                                    if (isPinned) "已取消置顶" else "已置顶"
                                                } else {
                                                    error ?: "操作失败"
                                                },
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(AppIcons.PushPin, contentDescription = null)
                                    }
                                )
                            }
                            if (uiState.isManageEnabled) {
                                DropdownMenuItem(
                                    text = { Text("编辑文章") },
                                    onClick = {
                                        showMenu = false
                                        val post = uiState.post ?: return@DropdownMenuItem
                                        editLauncher.launch(
                                            Intent(context, CreatePostActivity::class.java).apply {
                                                putExtra(CreatePostActivity.EXTRA_POST_ID, post.id)
                                                putExtra(CreatePostActivity.EXTRA_TITLE, post.title)
                                                putExtra(CreatePostActivity.EXTRA_CONTENT, post.content)
                                                putExtra(CreatePostActivity.EXTRA_CONTENT_TYPE, post.contentType)
                                            }
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(AppIcons.Edit, contentDescription = null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("删除文章", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showMenu = false
                                        showDeleteDialog = true
                                    },
                                    leadingIcon = {
                                        Icon(
                                            AppIcons.Delete,
                                            tint = MaterialTheme.colorScheme.error,
                                            contentDescription = null
                                        )
                                    }
                                )
                            }
                        }
                        IconButton(onClick = { showMenu = true }) {
                            AutoMirroredIcon(AppIcons.MoreVert, contentDescription = "更多")
                        }
                    }
                }
            )
        },
        bottomBar = {
            CommentBottomBar(
                hazeState = hazeState,
                liquidBackdrop = liquidBackdrop,
                enabled = uiState.post != null,
                isLiked = uiState.post?.isLiked == 1,
                isCollected = uiState.post?.isCollected == 1,
                isRewarded = uiState.post?.isReward == 1,
                likeCount = uiState.post?.likeNum ?: 0,
                commentCount = uiState.post?.commentNum ?: 0,
                collectCount = uiState.post?.collectNum ?: 0,
                rewardCount = uiState.post?.amountNum ?: 0.0,
                onInputClick = {
                    replyToComment = null
                    showInputSheet = true
                },
                onLikeClick = { viewModel.toggleLike() },
                onCommentClick = {
                    scope.launch {
                        if (listState.layoutInfo.totalItemsCount > 0) {
                            listState.animateScrollToItem(if (bigScreenMode) 0 else 1)
                        }
                    }
                },
                onCollectClick = { viewModel.toggleCollect() },
                onRewardClick = { showRewardPostDialog = true }
            )
        }
    ) { innerPadding ->
        val post = uiState.post
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (liquidBackdrop != null) {
                        Modifier
                            .layerBackdrop(liquidBackdrop)
                            .hazeSource(hazeState)
                    } else {
                        Modifier.hazeSource(hazeState)
                    }
                )
        ) {
            when {
                uiState.isLoadingDetail && post == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                }

                post == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            uiState.error ?: "加载失败",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    val commentsContent: LazyListScope.() -> Unit = {
                        item {
                            Text(
                                text = "评论",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        if (uiState.comments.isEmpty() && !uiState.isLoadingComments) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("暂无评论", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        items(uiState.comments, key = { it.id }) { comment ->
                            CommentThread(
                                modifier = Modifier.animateItem(),
                                comment = comment,
                                replyState = uiState.replyStates[comment.id],
                                likingCommentIds = uiState.likingCommentIds,
                                deletingCommentIds = uiState.deletingCommentIds,
                                canDeleteComment = { target ->
                                    uiState.isBaManager ||
                                        uiState.isManageEnabled ||
                                        (uiState.currentUserId.isNotBlank() && target.senderId == uiState.currentUserId)
                                },
                                onLikeClick = viewModel::toggleCommentLike,
                                onLoadReplies = { viewModel.loadReplies(comment.id) },
                                onRewardClick = { rewardCommentTarget = it },
                                onDeleteClick = { deleteCommentTarget = it },
                                onReplyClick = { target ->
                                    replyToComment = target
                                    replyRootId = comment.id
                                    showInputSheet = true
                                }
                            )
                        }

                        if (uiState.isLoadingComments) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AppLoadingIndicator(
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (bigScreenMode) {
                        val verticalPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding(),
                            bottom = innerPadding.calculateBottomPadding()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current)
                                )
                        ) {
                            LazyColumn(
                                contentPadding = verticalPadding,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            ) {
                                item(key = "post_header_${post.id}") {
                                    PostHeader(post = post, ba = uiState.ba, viewModel = viewModel)
                                }
                            }
                            VerticalDivider()
                            LazyColumn(
                                state = listState,
                                contentPadding = verticalPadding,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = commentsContent
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = innerPadding,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(key = "post_header_${post.id}") {
                                PostHeader(post = post, ba = uiState.ba, viewModel = viewModel)
                            }
                            commentsContent()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentBottomBar(
    hazeState: HazeState,
    liquidBackdrop: Backdrop?,
    enabled: Boolean,
    isLiked: Boolean,
    isCollected: Boolean,
    isRewarded: Boolean,
    likeCount: Int,
    commentCount: Int,
    collectCount: Int,
    rewardCount: Double,
    onInputClick: () -> Unit,
    onLikeClick: () -> Unit,
    onCommentClick: () -> Unit,
    onCollectClick: () -> Unit,
    onRewardClick: () -> Unit
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val liquidGlassBlur = LocalLiquidGlassBlur.current
    val controlSize = 48.dp
    val buttonShape = CircleShape
    val barColor = MaterialTheme.colorScheme.surfaceContainer
    val barStyle = HazeMaterials.thin().then {
        blurRadius(32.dp)
        noiseFactor(0f)
    }
    val useGlassBar = liquidGlassEnabled && liquidBackdrop != null
    val glassSurfaceColor = barColor.copy(alpha = 0.8f)

    @Composable
    fun Modifier.glassControl(
        shape: Shape,
        isInteractive: Boolean = true
    ): Modifier = glassControl(shape, liquidBackdrop, hazeState, useGlassBar, isInteractive)

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            barColor.copy(alpha = 0.6f),
                            barColor.copy(alpha = 0.8f)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(controlSize)
                    .glassControl(RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(enabled = enabled, onClick = onInputClick)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    AppIcons.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "说点什么…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .height(controlSize)
                    .glassControl(buttonShape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomBarAction(
                    icon = if (isLiked) AppFilledIcons.Favorite else AppIcons.Favorite,
                    count = likeCount.toString(),
                    tint = if (isLiked) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = enabled,
                    onClick = onLikeClick
                )
                BottomBarAction(
                    icon = AppIcons.ChatBubble,
                    count = commentCount.toString(),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = enabled,
                    onClick = onCommentClick
                )
                BottomBarAction(
                    icon = AppIcons.MonetizationOn,
                    count = formatRewardAmount(rewardCount),
                    tint = if (isRewarded) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = enabled,
                    onClick = onRewardClick
                )
                BottomBarAction(
                    icon = if (isCollected) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    count = collectCount.toString(),
                    tint = if (isCollected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    enabled = enabled,
                    onClick = onCollectClick
                )
            }
        }
    }
}

@Composable
private fun BottomBarAction(
    icon: ImageVector,
    count: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = count,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentInputSheet(
    replyTo: CommentItem?,
    onDismiss: () -> Unit,
    liquidGlassEnabled: Boolean,
    isSending: Boolean,
    onSend: (String) -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var text by remember { mutableStateOf("") }
    val canSend = text.isNotBlank() && !isSending

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (replyTo != null) {
                Text(
                    text = "回复 @${replyTo.senderNickname}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
                )
            }

            AppBasicTextField(
                value = text,
                onValueChange = { text = it },
                enabled = !isSending,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 260.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(
                                if (replyTo != null) "回复 @${replyTo.senderNickname}…" else "说点什么…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        inner()
                    }
                }
            )

            StyledButton(
                onClick = {
                    if (canSend) {
                        onSend(text.trim())
                    }
                },
                backdrop = if (liquidGlassEnabled) emptyBackdrop() else null,
                enabled = canSend,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(8.dp)
            ) {
                Text(if (isSending) "发送中…" else "发送")
            }
        }
    }
}

@Composable
private fun PostHeader(post: PostDetail, ba: BaDetail?, viewModel: PostDetailViewModel) {
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (post.isSticky > 0L) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        AppIcons.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "置顶",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Text(
                post.title,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(12.dp))

        if (post.contentType == 2) {
            MarkdownText(markdown = post.content, modifier = Modifier.fillMaxWidth())
        } else {
            SelectionContainer {
                Text(post.content, style = MaterialTheme.typography.bodyMedium)
            }
        }

        ba?.let {
            Spacer(Modifier.height(12.dp))
            BaCard(ba = it)
        }

        post.group?.takeIf { it.groupId.isNotEmpty() }?.let { group ->
            Spacer(Modifier.height(12.dp))
            GroupCard(group)
        }
    }
}

@Composable
private fun BaCard(ba: BaDetail) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        onClick = {
            BaDetailActivity.start(context, ba.id)
        },
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(url = ba.avatar, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(ba.name, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text(
                    "${ba.memberNum} 关注 · ${ba.postNum} 文章",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupCard(group: GroupInfo) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                ChatActivity.start(
                    context = context,
                    chatId = group.groupId,
                    chatType = 2,
                    chatName = group.name,
                    chatAvatar = group.avatarUrl
                )
            }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(url = group.avatarUrl, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(group.name, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text(
                    "${group.headcount} 人",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun flattenReplies(comments: List<CommentItem>): List<CommentItem> {
    val result = mutableListOf<CommentItem>()
    val visited = mutableSetOf<Int>()
    fun visit(items: List<CommentItem>, depth: Int) {
        if (depth > 20) return
        items.forEach { comment ->
            if (visited.add(comment.id)) {
                result.add(comment)
                visit(comment.replies, depth + 1)
            }
        }
    }
    visit(comments, 0)
    return result
}

@Composable
private fun CommentThread(
    comment: CommentItem,
    replyState: CommentRepliesState?,
    likingCommentIds: Set<Int>,
    deletingCommentIds: Set<Int>,
    canDeleteComment: (CommentItem) -> Boolean,
    onLikeClick: (Int) -> Unit,
    onLoadReplies: () -> Unit,
    onRewardClick: (CommentItem) -> Unit,
    onDeleteClick: (CommentItem) -> Unit,
    onReplyClick: (CommentItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val replies = remember(comment.replies, replyState?.replies, replyState?.page) {
        flattenReplies(if (replyState != null && replyState.page > 0) replyState.replies else comment.replies)
    }
    Column(modifier = modifier) {
        CommentRow(
            comment = comment,
            onReplyClick = { onReplyClick(comment) },
            onLikeClick = { onLikeClick(comment.id) },
            onRewardClick = { onRewardClick(comment) },
            onDeleteClick = if (canDeleteComment(comment)) ({ onDeleteClick(comment) }) else null,
            isLiking = comment.id in likingCommentIds,
            isDeleting = comment.id in deletingCommentIds
        )
        replies.forEach { reply ->
            key(reply.id) {
                CommentRow(
                    comment = reply,
                    onReplyClick = { onReplyClick(reply) },
                    onLikeClick = { onLikeClick(reply.id) },
                    onRewardClick = { onRewardClick(reply) },
                    onDeleteClick = if (canDeleteComment(reply)) ({ onDeleteClick(reply) }) else null,
                    isLiking = reply.id in likingCommentIds,
                    isDeleting = reply.id in deletingCommentIds,
                    isNested = true
                )
            }
        }
        val hasMore = if (replyState != null && replyState.page > 0) {
            replyState.hasMore
        } else {
            comment.repliesNum > replies.size
        }
        if (replyState?.isLoading == true) {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                AppLoadingIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else if (replyState?.error != null || hasMore) {
            TextButton(onClick = onLoadReplies, modifier = Modifier.padding(start = 48.dp)) {
                Text(
                    when {
                        replyState?.error != null -> "加载回复失败，点击重试"
                        replyState == null || replyState.page == 0 -> "查看全部 ${comment.repliesNum} 条回复"
                        else -> "加载更多回复"
                    }
                )
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: CommentItem,
    onReplyClick: () -> Unit,
    onLikeClick: () -> Unit,
    onRewardClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    isLiking: Boolean,
    isDeleting: Boolean = false,
    isNested: Boolean = false
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isNested) 48.dp else 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 4.dp
            )
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Avatar(
                url = comment.senderAvatar,
                size = if (isNested) 24.dp else 32.dp,
                modifier = Modifier.clickable {
                    ConversationDetailActivity.start(
                        context = context,
                        chatId = comment.senderId,
                        chatType = 1,
                        chatName = comment.senderNickname,
                        chatAvatar = comment.senderAvatar
                    )
                }
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = comment.senderNickname,
                    style = if (isNested) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = comment.createTimeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                SelectionContainer {
                    Text(
                        text = remember(comment.content) {
                            Regex("""@\[[^:\]]+:([^\]]+)]""").replace(comment.content) {
                                "@${it.groupValues[1]}"
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "回复",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onReplyClick)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.clickable(onClick = onRewardClick)
                    ) {
                        Icon(
                            AppIcons.MonetizationOn,
                            contentDescription = "打赏",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (comment.amountNum > 0.0) {
                                formatRewardAmount(comment.amountNum)
                            } else {
                                "打赏"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (onDeleteClick != null) {
                        Text(
                            text = if (isDeleting) "删除中" else "删除",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.clickable(enabled = !isDeleting, onClick = onDeleteClick)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = !isLiking, onClick = onLikeClick)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    if (comment.isLiked == "1") AppFilledIcons.Favorite else AppIcons.Favorite,
                    contentDescription = if (comment.isLiked == "1") "取消点赞" else "点赞",
                    modifier = Modifier.size(18.dp),
                    tint = if (comment.isLiked == "1") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (comment.likeNum > 0) comment.likeNum.toString() else "点赞",
                    fontSize = 11.sp,
                    color = if (comment.isLiked == "1") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostShareSheet(
    isSharing: Boolean,
    onDismiss: () -> Unit,
    onShare: (List<ForwardTarget>) -> Unit
) {
    val context = LocalContext.current
    val accountStorage = remember { AccountStorage.getInstance(context) }
    val conversationRepository = remember { ConversationRepository() }

    var isLoading by remember { mutableStateOf(true) }
    var targets by remember { mutableStateOf<List<ForwardTarget>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        val token = runCatching { accountStorage.getCurrentToken() }.getOrNull()
        if (token == null) {
            isLoading = false
            return@LaunchedEffect
        }
        val cached = UiCache.conversation.value
        val cachedSticky = UiCache.stickyConversations.value
        val merged = if (cached.isNotEmpty() || cachedSticky.isNotEmpty()) {
            mergeForwardTargets(cached, cachedSticky)
        } else {
            val convs = conversationRepository.getConversationList(token).getOrNull().orEmpty()
            val sticky = conversationRepository.getStickyList(token).getOrNull().orEmpty()
            mergeForwardTargets(convs, sticky)
        }
        targets = merged
        isLoading = false
    }

    val filtered = remember(targets, query) {
        if (query.isBlank()) targets
        else targets.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.chatId.contains(query, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSharing) onDismiss() },
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded, SheetValue.PartiallyExpanded))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                "分享到会话",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            AppOutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(AppIcons.Search, null) },
                placeholder = { Text("搜索会话") },
                shape = RoundedCornerShape(18.dp)
            )

            Spacer(Modifier.height(8.dp))

            when {
                isLoading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentAlignment = Alignment.Center
                ) { AppLoadingIndicator() }

                filtered.isEmpty() -> Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (query.isBlank()) "暂无可分享的会话" else "未找到相关会话",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(filtered, key = { "${it.chatType}:${it.chatId}" }) { target ->
                        val selected = target.chatId in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    else Color.Transparent
                                )
                                .clickable(enabled = !isSharing) {
                                    selectedIds = if (selected) {
                                        selectedIds - target.chatId
                                    } else {
                                        selectedIds + target.chatId
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Avatar(url = target.avatarUrl, size = 44.dp)
                            Text(
                                target.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                modifier = Modifier.size(22.dp),
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (selected) Icon(AppIcons.Check, "已选择", Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSharing,
                    modifier = Modifier.weight(1f)
                ) { Text("取消") }
                Button(
                    onClick = {
                        val selected = targets.filter { it.chatId in selectedIds }
                        if (selected.isNotEmpty()) onShare(selected)
                    },
                    enabled = selectedIds.isNotEmpty() && !isSharing,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSharing) {
                        AppLoadingIndicator(
                            Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("分享")
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RewardDialog(
    title: String,
    target: String,
    isSending: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amountText by remember { mutableStateOf("1") }
    val amount = amountText.toDoubleOrNull()
    val canConfirm = amount != null && amount > 0.0 && !isSending
    val presets = listOf(1.0, 5.0, 10.0, 50.0)

    AlertDialog(
        onDismissRequest = { if (!isSending) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = target,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                AppOutlinedTextField(
                    value = amountText,
                    onValueChange = { value ->
                        if (value.length <= 10 && value.all { it.isDigit() || it == '.' }) {
                            amountText = value
                        }
                    },
                    label = { Text("打赏金币数") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = amount == preset,
                            onClick = { amountText = formatRewardAmount(preset) },
                            label = { Text(formatRewardAmount(preset)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canConfirm,
                onClick = { amount?.let(onConfirm) }
            ) {
                Text(if (isSending) "打赏中…" else "打赏")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSending,
                onClick = onDismiss
            ) {
                Text("取消")
            }
        }
    )
}
