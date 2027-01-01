package com.juhao.murexide.ui.conversation

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.data.ConversationItem
import com.juhao.murexide.data.HomeSearchResult
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.theme.UiState
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import com.juhao.murexide.ui.conversationdetail.NewConversationActivity

@Composable
fun ConversationListScreen(
    modifier: Modifier = Modifier,
    token: String,
    accountId: String,
    innerPadding: PaddingValues,
    bigScreenMode: Boolean,
    onConversationClick: (ConversationItem) -> Unit,
    onCreateClick: (CreationKind) -> Unit = {},
    currentConversation: ConversationItem? = null,
    searchViewModel: HomeSearchViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>) =
            HomeSearchViewModel(token) as T
    })
) {
    val context = LocalContext.current
    val viewModel: ConversationViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = "conversation_$accountId",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val storage = AccountStorage.getInstance(context)
                return ConversationViewModel(token, accountId, storage) as T
            }
        }
    )

    val drafts by viewModel.drafts.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()

    val themeColor by UiState.themeColor
    val listContainerColor = if (themeColor == "WHITE") {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

    val listState = rememberLazyListState()
    val stickyIds by viewModel.stickyIds.collectAsStateWithLifecycle()
    val pullToRefreshState = rememberPullToRefreshState()

    var openSwipeKey by remember { mutableStateOf<String?>(null) }
    var showCreateMenu by remember { mutableStateOf(false) }

    val showSearchInTopBar by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0
        }
    }

    LaunchedEffect(uiState) {
        if (uiState is ConversationUiState.Success) {
            val conversations = (uiState as ConversationUiState.Success).conversations
            if (conversations.isNotEmpty()) {
                val firstVisibleIndex = listState.firstVisibleItemIndex
                val firstVisibleOffset = listState.firstVisibleItemScrollOffset
                if (firstVisibleIndex <= 1 && firstVisibleOffset < 200) {
                    listState.animateScrollToItem(0)
                }
            }
        }
    }

    DisposableEffect(viewModel) {
        viewModel.setForegroundSyncEnabled(true)
        onDispose { viewModel.setForegroundSyncEnabled(false) }
    }

    val scope = rememberCoroutineScope()
    val settingsStorage = remember { SettingsStorage(context) }
    val mergeSticky by settingsStorage.mergeStickyFlow.collectAsStateWithLifecycle(initialValue = false)
    val isStickyExpanded by settingsStorage.showStickyFlow.collectAsStateWithLifecycle(initialValue = true)

    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val searchBarState = rememberSearchBarState()
    val textFieldState = rememberTextFieldState()
    val scopeSearch = rememberCoroutineScope()

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collect { query -> searchViewModel.updateQuery(query) }
    }

    val inputField = @Composable {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            onSearch = { scopeSearch.launch { searchBarState.animateToCollapsed() } },
            placeholder = { Text("搜索&发现") },
            leadingIcon = {
                if (searchBarState.targetValue != SearchBarValue.Collapsed) {
                    IconButton(onClick = { scopeSearch.launch { searchBarState.animateToCollapsed() } }) {
                        AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
                    }
                } else {
                    AutoMirroredIcon(AppIcons.Search, contentDescription = null)
                }
            },
            trailingIcon = {
                if (textFieldState.text.isNotEmpty()) {
                    IconButton(onClick = { textFieldState.clearText() }) {
                        Icon(AppIcons.Close, contentDescription = "清除")
                    }
                }
            }
        )
    }

    val tabs = listOf("全部", "未读", "群聊", "用户", "机器人")
    val selectedTabIndex = when (filter) {
        ConversationFilter.ALL -> 0
        ConversationFilter.UNREAD -> 1
        ConversationFilter.GROUP -> 2
        ConversationFilter.USER -> 3
        ConversationFilter.BOT -> 4
    }

    StyledScaffold(
        modifier = modifier,
        title = { Text("Murexide") },
        actions = {
            AnimatedVisibility(
                visible = showSearchInTopBar,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                IconButton(onClick = { scopeSearch.launch { searchBarState.animateToExpanded() } }) {
                    Icon(AppIcons.Search, contentDescription = "搜索")
                }
            }
            Box {
                IconButton(onClick = { showCreateMenu = true }) {
                    Icon(AppIcons.Add, contentDescription = "添加")
                }
                DropdownMenu(
                    expanded = showCreateMenu,
                    onDismissRequest = { showCreateMenu = false },
                    shape = MenuDefaults.standaloneGroupShape
                ) {
                    DropdownMenuItem(
                        text = { Text("添加会话") },
                        onClick = {
                            showCreateMenu = false
                            NewConversationActivity.start(context)
                        },
                        leadingIcon = { Icon(AppIcons.Add, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text("创建群聊") },
                        onClick = {
                            showCreateMenu = false
                            onCreateClick(CreationKind.GROUP)
                        },
                        leadingIcon = { Icon(AppIcons.Group, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text("创建机器人") },
                        onClick = {
                            showCreateMenu = false
                            onCreateClick(CreationKind.BOT)
                        },
                        leadingIcon = { Icon(AppIcons.SmartToy, contentDescription = null) }
                    )
                }
            }
        }
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(listContainerColor)
        ) {
            val state = uiState
            if (state is ConversationUiState.Success) {
                val filteredConversations = state.conversations.filter { conversation ->
                    when (filter) {
                        ConversationFilter.ALL -> true
                        ConversationFilter.UNREAD -> conversation.hasUnread || conversation.isAtMentioned
                        ConversationFilter.GROUP -> conversation.chatType == 2
                        ConversationFilter.USER -> conversation.chatType == 1
                        ConversationFilter.BOT -> conversation.chatType == 3
                    }
                }

                val (stickyConvs, normalConvs) = filteredConversations.partition {
                    stickyIds.contains(it.chatId)
                }
                
                val allowCollapseSticky = stickyConvs.size > 5
                val isStickyCollapsed = !isStickyExpanded && allowCollapseSticky

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refresh() },
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        PullToRefreshDefaults.Indicator(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = contentPadding.calculateTopPadding() + 4.dp),
                            isRefreshing = isRefreshing,
                            state = pullToRefreshState
                        )
                    }
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = contentPadding
                    ) {
                        item(key = "searchBar") {
                            ConversationSearchHeader(
                                onSearchClick = {
                                    scopeSearch.launch { searchBarState.animateToExpanded() }
                                }
                            )
                        }

                        item(key = "tabBar") {
                            CapsuleTabBar(
                                tabs = tabs,
                                selectedTabIndex = selectedTabIndex,
                                onTabSelected = { index ->
                                    val newFilter = when (index) {
                                        0 -> ConversationFilter.ALL
                                        1 -> ConversationFilter.UNREAD
                                        2 -> ConversationFilter.GROUP
                                        3 -> ConversationFilter.USER
                                        4 -> ConversationFilter.BOT
                                        else -> ConversationFilter.ALL
                                    }
                                    viewModel.setFilter(newFilter)
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }

                        val totalItems = stickyConvs.size + normalConvs.size

                        if (totalItems == 0) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillParentMaxSize()
                                        .padding(top = 24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmptyPlaceholder(
                                        icon = AppIcons.ChatBubble,
                                        title = when (filter) {
                                            ConversationFilter.ALL -> "还没有聊天"
                                            ConversationFilter.UNREAD -> "没有未读消息"
                                            ConversationFilter.GROUP -> "还没有群聊"
                                            ConversationFilter.USER -> "还没有好友会话"
                                            ConversationFilter.BOT -> "还没有机器人"
                                        },
                                        subtitle = when (filter) {
                                            ConversationFilter.ALL -> "点右上角按钮开始创建群聊或机器人"
                                            ConversationFilter.UNREAD -> "全部消息都已读完"
                                            ConversationFilter.GROUP -> "点右上角按钮创建一个群聊"
                                            ConversationFilter.USER -> "去联系人页面开始一段对话吧"
                                            ConversationFilter.BOT -> "点右上角按钮创建一个机器人"
                                        }
                                    )
                                }
                            }
                        } else {
                            if (!mergeSticky && stickyConvs.isNotEmpty()) {
                                item(key = "stickyRow") {
                                    StickyConversationsRow(
                                        conversations = stickyConvs,
                                        onConversationClick = { conversation ->
                                            openSwipeKey = null
                                            viewModel.clearUnread(conversation.chatId, conversation.chatType)
                                            onConversationClick(conversation)
                                        }
                                    )
                                }
                                item(key = "stickyDivider") {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }

                            if (mergeSticky && allowCollapseSticky) {
                                item(key = "collapseStickyButton") {
                                    val bkgolor = if (themeColor != "WHITE") {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                    ListItem(
                                        onClick = {
                                            scope.launch {
                                                settingsStorage.setShowSticky(!isStickyExpanded)
                                            }
                                        },
                                        leadingContent = {
                                            Icon(
                                                imageVector = if (isStickyCollapsed) AppIcons.KeyboardArrowDown else AppIcons.KeyboardArrowUp,
                                                contentDescription = null
                                            )
                                        },
                                        colors = ListItemDefaults.colors(
                                            containerColor = bkgolor
                                        )
                                    ) {
                                        Text(
                                            if (isStickyCollapsed) "${stickyConvs.size}个置顶会话" else "折叠置顶会话",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }

                            items(
                                items = if (mergeSticky) {
                                    if (isStickyCollapsed) normalConvs else (stickyConvs + normalConvs)
                                } else filteredConversations,
                                key = { item -> "conv_${item.chatType}:${item.chatId}" }
                            ) { conversation ->
                                val isItemSticky = stickyIds.contains(conversation.chatId)
                                SwipeableConversationItem(
                                    modifier = Modifier.animateItem(),
                                    conversation = conversation,
                                    draft = drafts["${conversation.chatType}_${conversation.chatId}"],
                                    isSelected = currentConversation?.chatId == conversation.chatId &&
                                            currentConversation.chatType == conversation.chatType &&
                                            bigScreenMode,
                                    isSticky = isItemSticky,
                                    highlightSticky = mergeSticky && isItemSticky,
                                    openItemKey = openSwipeKey,
                                    onOpen = { openSwipeKey = it },
                                    onClick = {
                                        openSwipeKey = null
                                        viewModel.clearUnread(conversation.chatId, conversation.chatType)
                                        onConversationClick(conversation)
                                    },
                                    onPin = { viewModel.pinConversation(conversation) },
                                    onUnpin = { viewModel.unpinConversation(conversation) },
                                    onDelete = { viewModel.removeConversation(conversation) }
                                )
                            }
                        }
                        
                        item {
                            Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
                        }
                    }
                }
            } else if (state is ConversationUiState.Error) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyPlaceholder(
                        icon = AppIcons.Warning,
                        title = "加载失败",
                        subtitle = state.message,
                        primaryButton = {
                            Button(onClick = { viewModel.refresh() }) {
                                Text("重试")
                            }
                        }
                    )
                }
            }
        }
    }

    ExpandedFullScreenSearchBar(
        state = searchBarState,
        inputField = inputField
    ) {
        when {
            searchState.isLoading && searchState.results.isEmpty() -> LoadingScreen(Modifier)
            searchState.error != null -> EmptyPlaceholder(
                icon = AppIcons.Warning,
                title = "搜索失败",
                subtitle = searchState.error,
                primaryButton = {
                    TextButton(onClick = searchViewModel::retry) {
                        Text("重试")
                    }
                }
            )
            searchState.results.isEmpty() -> EmptyPlaceholder(
                icon = if (searchState.hasSearched) AppIcons.Search else AppIcons.Inbox,
                title = if (searchState.hasSearched) "未找到相关结果" else "暂无搜索内容",
                subtitle = if (searchState.hasSearched) "换个关键词试试" else "输入关键词开始搜索"
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
            ) {
                listOf(1 to "用户", 2 to "群聊", 3 to "机器人").forEach { (type, title) ->
                    val items = searchState.resultsFor(type)
                    if (items.isNotEmpty()) {
                        item {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp)
                            )
                        }
                        items(items, key = { "${it.chatType}:${it.chatId}" }) { result ->
                            SearchRow(result, { result ->
                                ConversationDetailActivity.start(
                                    context,
                                    result.chatId,
                                    result.chatType,
                                    result.name,
                                    result.avatarUrl
                                )
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationSearchHeader(
    onSearchClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onSearchClick,
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    AppIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "搜索&发现",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StickyConversationsRow(
    conversations: List<ConversationItem>,
    onConversationClick: (ConversationItem) -> Unit
) {
    val themeColor by UiState.themeColor
    val itemColor = if (themeColor != "WHITE") {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(conversations, key = { "${it.chatType}:${it.chatId}" }) { conversation ->
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = { onConversationClick(conversation) }
                    )
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box {
                    Avatar(url = conversation.avatarUrl, size = 48.dp)
                    if (conversation.certificationLevel >= 1) {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            modifier = Modifier
                                .border(width = 1.dp, color = itemColor, shape = CircleShape)
                                .align(Alignment.BottomEnd)
                        ) {
                            Text(
                                if (conversation.certificationLevel == 1) "官" else "城",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = conversation.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private enum class SwipeState {
    Closed,
    Open
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeableConversationItem(
    modifier: Modifier = Modifier,
    conversation: ConversationItem,
    draft: String? = null,
    isSelected: Boolean = false,
    isSticky: Boolean = false,
    highlightSticky: Boolean = isSticky,
    openItemKey: String?,
    onOpen: (String?) -> Unit,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    onDelete: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val buttonWidth = 80.dp
    val totalWidth = buttonWidth * 2
    val totalWidthPx = with(density) { totalWidth.toPx() }

    val itemKey = "${conversation.chatType}:${conversation.chatId}"

    val state = remember { AnchoredDraggableState(SwipeState.Closed) }
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = state,
        positionalThreshold = { distance -> distance * 0.5f },
        animationSpec = spring()
    )

    LaunchedEffect(totalWidthPx) {
        state.updateAnchors(
            DraggableAnchors {
                SwipeState.Closed at 0f
                SwipeState.Open at -totalWidthPx
            }
        )
    }

    LaunchedEffect(openItemKey) {
        if (openItemKey != itemKey && state.currentValue == SwipeState.Open) {
            state.animateTo(SwipeState.Closed)
        }
    }

    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeState.Open) {
            onOpen(itemKey)
        }
    }

    val themeColor by UiState.themeColor
    val listItemColor = if (isSelected)
        MaterialTheme.colorScheme.surfaceBright
    else if ((highlightSticky && themeColor != "WHITE") || (!highlightSticky && themeColor == "WHITE")) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surface
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(listItemColor)
            .anchoredDraggable(
                state = state,
                orientation = Orientation.Horizontal,
                flingBehavior = flingBehavior
            )
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .clip(
                    RoundedCornerShape(
                        topEnd = 16.dp,
                        bottomEnd = 16.dp
                    )
                )
                .width(totalWidth)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                        scope.launch { state.animateTo(SwipeState.Closed) }
                        onOpen(null)
                        if (isSticky) onUnpin() else onPin()
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = AppIcons.Keep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = if (isSticky) "取消置顶" else "置顶",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                        scope.launch { state.animateTo(SwipeState.Closed) }
                        onOpen(null)
                        onDelete()
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = AppIcons.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "删除",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    val offset = state.offset
                    val px = if (offset.isNaN()) 0f else offset
                    IntOffset(px.roundToInt(), 0)
                }
        ) {
            ConversationItem(
                modifier = Modifier,
                conversation = conversation,
                draft = draft,
                listItemColor = listItemColor,
                isSelected = isSelected,
                isSticky = isSticky,
                onClick = {
                    if (state.currentValue == SwipeState.Open) {
                        scope.launch { state.animateTo(SwipeState.Closed) }
                        onOpen(null)
                    } else {
                        onClick()
                    }
                }
            )
        }
    }
}

@Composable
fun ConversationItem(
    modifier: Modifier = Modifier,
    conversation: ConversationItem,
    draft: String? = null,
    listItemColor: Color,
    isSelected: Boolean = false,
    isSticky: Boolean = false,
    onClick: () -> Unit
) {
    ListItem(
        modifier = modifier,
        onClick = onClick,
        leadingContent = {
            Box {
                Avatar(url = conversation.avatarUrl, size = 52.dp)
                if (conversation.certificationLevel >= 1) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier
                            .border(width = 1.dp, color = listItemColor, shape = CircleShape)
                            .align(Alignment.BottomEnd)
                    ) {
                        Text(if (conversation.certificationLevel == 1) "官" else "城")
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = listItemColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = conversation.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatTime(conversation.timestampMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                if (!draft.isNullOrBlank()) {
                    Row(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "[草稿]",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = draft,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = conversation.chatContent,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (conversation.doNotDisturb == 1) {
                    Icon(
                        imageVector = AppIcons.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }

                if (conversation.hasUnread || conversation.isAtMentioned) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Badges(
                        doNotDisturb = conversation.doNotDisturb == 1,
                        hasUnread = conversation.hasUnread,
                        isAtMentioned = conversation.isAtMentioned,
                        unreadCount = conversation.unreadMessage
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingScreen(modifier: Modifier = Modifier) = Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.Center
) { AppLoadingIndicator() }

@Composable
private fun SearchRow(result: HomeSearchResult, onClick: (HomeSearchResult) -> Unit) {
    ListItem(
        onClick = { onClick(result) },
        leadingContent = {
            Avatar(url = result.avatarUrl, size = 44.dp)
        },
        trailingContent = {
            Icon(
                if (result.chatType == 2) AppIcons.Group else if (result.chatType == 3) AppIcons.SmartToy else AppIcons.Person,
                modifier = Modifier.size(18.dp),
                contentDescription = null
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(result.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (result.introduction.isNotBlank()) {
                Text(
                    result.introduction,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Badges(
    doNotDisturb: Boolean,
    hasUnread: Boolean,
    isAtMentioned: Boolean,
    unreadCount: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (isAtMentioned) {
            Badge(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            ) {
                Text("@", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (hasUnread) {
            Badge(
                containerColor = if (doNotDisturb) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                contentColor = if (doNotDisturb) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimary
            ) {
                AnimatedContent(
                    targetState = unreadCount,
                    transitionSpec = {
                        if (targetState < initialState) {
                            slideInVertically(
                                initialOffsetY = { fullHeight -> fullHeight },
                                animationSpec = tween(200)
                            ) togetherWith slideOutVertically(
                                targetOffsetY = { fullHeight -> -fullHeight },
                                animationSpec = tween(200)
                            )
                        } else {
                            slideInVertically(
                                initialOffsetY = { fullHeight -> -fullHeight },
                                animationSpec = tween(200)
                            ) togetherWith slideOutVertically(
                                targetOffsetY = { fullHeight -> fullHeight },
                                animationSpec = tween(200)
                            )
                        }
                    },
                    label = "unread_count"
                ) { count ->
                    Text("$count", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun formatTime(timestampMs: Long): String {
    if (timestampMs <= 0) return ""

    val date = Date(timestampMs)
    val now = Date()

    val todayCalendar = Calendar.getInstance().apply {
        time = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val dateCalendar = Calendar.getInstance().apply {
        time = date
    }

    return when {
        date.after(todayCalendar.time) -> {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        }

        dateCalendar.get(Calendar.YEAR) == todayCalendar.get(Calendar.YEAR) -> {
            SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(date)
        }

        else -> {
            SimpleDateFormat("yyyy/M/d HH:mm", Locale.getDefault()).format(date)
        }
    }
}
