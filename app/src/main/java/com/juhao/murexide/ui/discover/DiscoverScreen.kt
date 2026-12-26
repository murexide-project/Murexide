package com.juhao.murexide.ui.discover

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.juhao.murexide.data.BotBanner
import com.juhao.murexide.data.BotStoreItem
import com.juhao.murexide.data.GroupCategoryItem
import com.juhao.murexide.data.GroupRecommendItem
import com.juhao.murexide.ui.community.plus
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.components.CapsuleTabBar
import com.juhao.murexide.ui.components.EmptyPlaceholder
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsGroupSurface
import com.juhao.murexide.ui.components.StyledScaffold
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.utils.UrlSchemeHandler
import com.juhao.murexide.utils.isYunhuImageUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    token: String,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val viewModel: DiscoverViewModel = viewModel(
        key = "discover_$token",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DiscoverViewModel(token) as T
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val groupSearchState by viewModel.groupSearchState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val searchBarState = rememberSearchBarState()
    val textFieldState = rememberTextFieldState()
    val scope = rememberCoroutineScope()

    val tabs = listOf(
        DiscoverTab.BOTS to "机器人广场",
        DiscoverTab.GROUPS to "群聊推荐"
    )
    val selectedIndex = tabs.indexOfFirst { it.first == uiState.currentTab }.coerceAtLeast(0)

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collect { query -> viewModel.searchGroups(query) }
    }

    val openGroup: (GroupRecommendItem) -> Unit = { group ->
        ConversationDetailActivity.start(
            context = context,
            chatId = group.groupId,
            chatType = 2,
            chatName = group.name,
            chatAvatar = group.avatarUrl
        )
    }

    val inputField = @Composable {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            onSearch = { scope.launch { searchBarState.animateToCollapsed() } },
            placeholder = { Text("搜索群聊") },
            leadingIcon = {
                if (searchBarState.targetValue != SearchBarValue.Collapsed) {
                    IconButton(onClick = {
                        scope.launch { searchBarState.animateToCollapsed() }
                    }) {
                        AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
                    }
                } else {
                    Icon(AppIcons.Search, contentDescription = null)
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

    StyledScaffold(
        modifier = modifier,
        title = { Text("发现") },
        actions = if (uiState.currentTab == DiscoverTab.GROUPS) {
            {
                IconButton(onClick = {
                    scope.launch { searchBarState.animateToExpanded() }
                }) {
                    Icon(AppIcons.Search, contentDescription = "搜索")
                }
            }
        } else null,
        extraContent = {
            CapsuleTabBar(
                tabs = tabs.map { it.second },
                selectedTabIndex = selectedIndex,
                onTabSelected = { index -> viewModel.selectTab(tabs[index].first) },
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    ) { contentPadding ->
        val combinedPadding = innerPadding + contentPadding
        when (uiState.currentTab) {
            DiscoverTab.BOTS -> BotsTabContent(
                banners = uiState.banners,
                bots = uiState.bots,
                isLoading = uiState.isLoadingBots,
                isRefreshing = uiState.isRefreshingBots,
                contentPadding = combinedPadding,
                onRefresh = viewModel::refreshBots,
                onBannerClick = { banner -> openBanner(context, banner) },
                onBotClick = { bot ->
                    ConversationDetailActivity.start(
                        context = context,
                        chatId = bot.chatId,
                        chatType = bot.chatTypeValue,
                        chatName = bot.nickname,
                        chatAvatar = bot.avatarUrl
                    )
                }
            )

            DiscoverTab.GROUPS -> GroupsTabContent(
                categories = uiState.categories,
                selectedParent = uiState.selectedParent,
                selectedCategoryId = uiState.selectedCategoryId,
                groups = uiState.groups,
                isLoading = uiState.isLoadingGroups,
                isRefreshing = uiState.isRefreshingGroups,
                contentPadding = combinedPadding,
                onParentSelected = viewModel::selectParent,
                onCategorySelected = viewModel::selectCategory,
                onRefresh = viewModel::refreshGroups,
                onGroupClick = openGroup
            )
        }
    }

    ExpandedFullScreenSearchBar(
        state = searchBarState,
        inputField = inputField
    ) {
        val listState = rememberLazyListState()
        when {
            groupSearchState.isSearching && groupSearchState.results.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                AppLoadingIndicator()
            }

            groupSearchState.error != null && groupSearchState.results.isEmpty() -> EmptyPlaceholder(
                modifier = Modifier.fillMaxSize(),
                icon = AppIcons.Warning,
                title = "搜索失败",
                subtitle = groupSearchState.error
            )

            groupSearchState.results.isEmpty() && groupSearchState.hasSearched -> EmptyPlaceholder(
                modifier = Modifier.fillMaxSize(),
                icon = AppIcons.Search,
                title = "未找到相关群聊",
                subtitle = "换个关键词试试"
            )

            groupSearchState.results.isEmpty() -> EmptyPlaceholder(
                modifier = Modifier.fillMaxSize(),
                icon = AppIcons.Inbox,
                title = "搜索群聊",
                subtitle = "输入关键词开始搜索"
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = innerPadding
            ) {
                itemsIndexed(
                    groupSearchState.results,
                    key = { _, group -> "search_${group.groupId}:${group.id}" }
                ) { index, group ->
                    SettingsGroupSurface(
                        isTop = index == 0,
                        isBottom = index == groupSearchState.results.lastIndex,
                        onClick = { openGroup(group) }
                    ) {
                        GroupRow(group = group)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotsTabContent(
    banners: List<BotBanner>,
    bots: List<BotStoreItem>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onBannerClick: (BotBanner) -> Unit,
    onBotClick: (BotStoreItem) -> Unit
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding
        ) {
            when {
                isLoading && bots.isEmpty() && banners.isEmpty() -> {
                    item {
                        Box(
                            Modifier.fillMaxWidth().height(280.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator()
                        }
                    }
                }

                bots.isEmpty() && banners.isEmpty() -> {
                    item {
                        Box(
                            Modifier.fillMaxWidth().height(280.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("暂无内容", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                else -> {
                    if (banners.isNotEmpty()) {
                        item {
                            Box(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                                BotBannerPager(banners = banners, onBannerClick = onBannerClick)
                            }
                        }
                    }

                    if (bots.isNotEmpty()) {
                        item {
                            SettingsGroupHeader("推荐机器人")
                        }
                        itemsIndexed(bots, key = { _, bot -> bot.chatId }) { index, bot ->
                            SettingsGroupSurface(
                                isTop = index == 0,
                                isBottom = index == bots.lastIndex,
                                onClick = { onBotClick(bot) }
                            ) {
                                BotRow(bot = bot)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotBannerPager(
    banners: List<BotBanner>,
    onBannerClick: (BotBanner) -> Unit
) {
    val pagerState = rememberPagerState { banners.size }
    val context = LocalContext.current

    LaunchedEffect(pagerState, banners.size) {
        if (banners.size <= 1) return@LaunchedEffect
        while (true) {
            delay(4000)
            val next = (pagerState.currentPage + 1) % banners.size
            pagerState.animateScrollToPage(next)
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val banner = banners[page]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { onBannerClick(banner) }
            ) {
                AsyncImage(
                    model = discoverImageRequest(context, banner.imageUrl),
                    contentDescription = banner.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                if (banner.title.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(76.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                                )
                            )
                    )
                    Text(
                        text = banner.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp)
                    )
                }
            }
        }

        if (banners.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(banners.size) { index ->
                    val selected = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .size(if (selected) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (selected) 0.95f else 0.5f))
                    )
                }
            }
        }
    }
}

@Composable
private fun BotRow(
    bot: BotStoreItem
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(url = bot.avatarUrl, size = 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bot.nickname,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (bot.introduction.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = bot.introduction,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (bot.userCount > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${bot.userCount} 人使用",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupsTabContent(
    categories: List<GroupCategoryItem>,
    selectedParent: GroupCategoryItem?,
    selectedCategoryId: Int,
    groups: List<GroupRecommendItem>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    contentPadding: PaddingValues,
    onParentSelected: (GroupCategoryItem?) -> Unit,
    onCategorySelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onGroupClick: (GroupRecommendItem) -> Unit
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding
        ) {
            if (categories.isNotEmpty()) {
                val parentLabels = listOf("全部") + categories.map { it.name }
                val parentSelectedIndex = categories.indexOfFirst { it.id == selectedParent?.id } + 1
                item(key = "parent_categories") {
                    CapsuleTabBar(
                        tabs = parentLabels,
                        selectedTabIndex = parentSelectedIndex,
                        onTabSelected = { index ->
                            onParentSelected(if (index == 0) null else categories[index - 1])
                        },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                val parent = selectedParent
                val subItems = parent?.subItems
                if (parent != null && !subItems.isNullOrEmpty()) {
                    val subLabels = listOf("全部") + subItems.map { it.name }
                    val subSelectedIndex = if (selectedCategoryId == parent.id) {
                        0
                    } else {
                        subItems.indexOfFirst { it.id == selectedCategoryId } + 1
                    }
                    item(key = "sub_categories") {
                        CapsuleTabBar(
                            tabs = subLabels,
                            selectedTabIndex = subSelectedIndex,
                            onTabSelected = { index ->
                                onCategorySelected(if (index == 0) parent.id else subItems[index - 1].id)
                            },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
                item(key = "categories_spacer") {
                    Spacer(Modifier.height(8.dp))
                }
            }

            when {
                isLoading && groups.isEmpty() -> {
                    item(key = "groups_loading") {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator()
                        }
                    }
                }

                groups.isEmpty() -> {
                    item(key = "groups_empty") {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "没有找到相关群聊",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    itemsIndexed(groups, key = { _, group -> group.groupId }) { index, group ->
                        SettingsGroupSurface(
                            isTop = index == 0,
                            isBottom = index == groups.lastIndex,
                            onClick = { onGroupClick(group) }
                        ) {
                            GroupRow(group = group)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    group: GroupRecommendItem
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(url = group.avatarUrl, size = 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (group.introduction.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = group.introduction,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val meta = groupMeta(group)
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = meta,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun groupMeta(group: GroupRecommendItem): String {
    val parts = mutableListOf<String>()
    if (group.headcount > 0) parts.add("${group.headcount} 位成员")
    if (group.category.isNotBlank()) parts.add(group.category)
    return parts.joinToString(" · ")
}

private fun discoverImageRequest(context: Context, url: String): ImageRequest {
    return ImageRequest.Builder(context)
        .data(url)
        .apply {
            if (isYunhuImageUrl(url)) {
                setHeader("Referer", "https://myapp.jwznb.com")
            }
        }
        .build()
}

private fun openBanner(context: Context, banner: BotBanner) {
    val url = banner.targetUrl
    if (url.isBlank()) return
    if (UrlSchemeHandler.handle(context, url)) return
    com.juhao.murexide.utils.BrowserLauncher.open(context, url)
}
