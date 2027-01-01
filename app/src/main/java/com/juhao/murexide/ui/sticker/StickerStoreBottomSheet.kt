package com.juhao.murexide.ui.sticker

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.juhao.murexide.data.StickerDirectoryPack
import com.juhao.murexide.data.StickerDirectoryPreviewItem
import com.juhao.murexide.data.StickerDirectorySort
import com.juhao.murexide.data.StickerPack
import com.juhao.murexide.data.StickerSearchMode
import com.juhao.murexide.data.resolveStickerUrl
import com.juhao.murexide.repository.ExpressionRepository
import com.juhao.murexide.repository.StickerDirectoryRepository
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.EmptyPlaceholder
import com.juhao.murexide.ui.components.ExpressiveDropdownMenu
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val STORE_PAGE_SIZE = 30
private const val MAX_PREVIEW_COUNT = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerStoreBottomSheet(
    token: String,
    currentUserId: String = "",
    collectedPackIds: Set<Long>,
    initialMyCreatedOnly: Boolean = false,
    onDismiss: () -> Unit,
    onPackAdded: (StickerPack) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val expressionRepository = remember { ExpressionRepository() }
    val directoryRepository = remember { StickerDirectoryRepository() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()

    var searchQuery by remember { mutableStateOf("") }
    var searchMode by remember { mutableStateOf(StickerSearchMode.NAME) }
    var myCreatedOnly by remember(initialMyCreatedOnly, currentUserId) {
        mutableStateOf(initialMyCreatedOnly && currentUserId.isNotBlank())
    }
    var sortOption by remember { mutableStateOf(StickerDirectorySort.CREATED_DESC) }
    var showSortMenu by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var packs by remember { mutableStateOf<List<StickerDirectoryPack>>(emptyList()) }
    var totalCount by remember { mutableIntStateOf(0) }
    var nextOffset by remember { mutableIntStateOf(0) }
    var requestToken by remember { mutableIntStateOf(0) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var localAddedIds by remember(collectedPackIds) { mutableStateOf(collectedPackIds) }
    var addingPackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val hasActiveFilter = searchQuery.isNotBlank() || myCreatedOnly
    val hasMore = packs.size < totalCount && nextOffset < totalCount

    suspend fun performFetch(reset: Boolean) {
        val trimmed = searchQuery.trim()
        val parsedPackId: Long? = if (searchMode == StickerSearchMode.PACK_ID && trimmed.isNotEmpty()) {
            trimmed.toLongOrNull()?.takeIf { it >= 1L }
        } else {
            null
        }

        if (searchMode == StickerSearchMode.PACK_ID && trimmed.isNotEmpty() && parsedPackId == null) {
            isLoading = false
            isLoadingMore = false
            packs = emptyList()
            totalCount = 0
            nextOffset = 0
            errorMessage = "请输入有效的正整数表情包 ID"
            loadMoreError = null
            return
        }

        val currentReq = if (reset) {
            requestToken += 1
            requestToken
        } else {
            requestToken
        }

        val offset = if (reset) 0 else nextOffset
        if (reset) {
            isLoading = true
            isLoadingMore = false
            errorMessage = null
            loadMoreError = null
        } else {
            if (isLoading || isLoadingMore || !hasMore) return
            isLoadingMore = true
            loadMoreError = null
        }

        val result = if (myCreatedOnly && currentUserId.isNotBlank() && trimmed.isEmpty()) {
            directoryRepository.getUserPacks(
                userId = currentUserId,
                sort = sortOption,
                limit = STORE_PAGE_SIZE,
                offset = offset
            )
        } else {
            directoryRepository.searchPacks(
                name = if (searchMode == StickerSearchMode.NAME) trimmed.takeIf { it.isNotEmpty() } else null,
                authorName = if (searchMode == StickerSearchMode.AUTHOR_NAME) trimmed.takeIf { it.isNotEmpty() } else null,
                authorId = if (myCreatedOnly && currentUserId.isNotBlank()) {
                    currentUserId
                } else if (searchMode == StickerSearchMode.AUTHOR_ID) {
                    trimmed.takeIf { it.isNotEmpty() }
                } else {
                    null
                },
                packId = parsedPackId,
                sort = sortOption,
                limit = STORE_PAGE_SIZE,
                offset = offset
            )
        }

        if (currentReq != requestToken) return

        result
            .onSuccess { page ->
                totalCount = page.total
                if (reset) {
                    packs = page.items.distinctBy { it.id }
                    nextOffset = page.items.size
                    isLoading = false
                    if (packs.isNotEmpty()) {
                        listState.scrollToItem(0)
                    }
                } else {
                    packs = (packs + page.items).distinctBy { it.id }
                    nextOffset = offset + page.items.size
                    isLoadingMore = false
                }
            }
            .onFailure { err ->
                val message = err.message ?: "查询表情包失败"
                if (reset) {
                    errorMessage = message
                    isLoading = false
                } else {
                    loadMoreError = message
                    isLoadingMore = false
                }
            }
    }

    // Debounced auto-search when query, search mode, sort, or manual refresh changes
    LaunchedEffect(searchQuery, searchMode, myCreatedOnly, sortOption, refreshNonce) {
        if (searchQuery.isNotBlank()) {
            delay(320L)
        }
        performFetch(reset = true)
    }

    // Infinite scroll pagination trigger
    LaunchedEffect(listState, packs.size, totalCount, isLoading, isLoadingMore, loadMoreError) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val totalItems = layoutInfo.totalItemsCount
            totalItems > 0 && lastVisibleIndex >= totalItems - 5
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && !isLoading && !isLoadingMore && hasMore && loadMoreError == null) {
                    performFetch(reset = false)
                }
            }
    }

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
                        text = "表情包查询",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    val subtitleText = when {
                        isLoading && packs.isEmpty() -> "正在从表情包目录加载…"
                        totalCount > 0 && hasActiveFilter -> "找到 $totalCount 个匹配的表情包"
                        totalCount > 0 -> "已收录 $totalCount 个表情包，点击卡片可查看全部"
                        else -> "按名称、作者或 ID 检索并一键添加到面板"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("sticker_store_sort_btn")
                    ) {
                        Icon(AppIcons.Tune, contentDescription = "排序方式")
                    }
                    ExpressiveDropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        StickerDirectorySort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontWeight = if (option == sortOption) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        }
                                    )
                                },
                                trailingIcon = if (option == sortOption) {
                                    {
                                        Icon(
                                            imageVector = AppIcons.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else null,
                                onClick = {
                                    showSortMenu = false
                                    if (sortOption != option) {
                                        sortOption = option
                                    }
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { refreshNonce += 1 },
                    enabled = !isLoading,
                    modifier = Modifier.testTag("sticker_store_refresh_btn")
                ) {
                    Icon(AppIcons.Refresh, contentDescription = "刷新列表")
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(searchMode.placeholder) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("sticker_store_clear_search_btn")
                        ) {
                            Icon(AppIcons.Close, contentDescription = "清空搜索")
                        }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (searchMode) {
                        StickerSearchMode.PACK_ID -> KeyboardType.Number
                        StickerSearchMode.AUTHOR_ID -> KeyboardType.Ascii
                        StickerSearchMode.NAME, StickerSearchMode.AUTHOR_NAME -> KeyboardType.Text
                    },
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        scope.launch { performFetch(reset = true) }
                    }
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sticker_store_search_input")
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentUserId.isNotBlank()) {
                    FilterChip(
                        selected = myCreatedOnly,
                        onClick = {
                            myCreatedOnly = !myCreatedOnly
                            if (myCreatedOnly) {
                                searchMode = StickerSearchMode.NAME
                            }
                        },
                        label = { Text("我创建的") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (myCreatedOnly) AppIcons.Check else AppIcons.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("sticker_search_mode_my_created")
                    )
                }

                StickerSearchMode.entries.forEach { mode ->
                    val selected = !myCreatedOnly && searchMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = {
                            myCreatedOnly = false
                            if (searchMode != mode) {
                                searchMode = mode
                            }
                        },
                        label = { Text(mode.label) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("sticker_search_mode_${mode.name.lowercase()}")
                    )
                }

                AssistChip(
                    onClick = { showSortMenu = true },
                    label = { Text(sortOption.label) },
                    trailingIcon = {
                        Icon(
                            imageVector = AppIcons.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("sticker_store_sort_chip")
                )
            }

            Spacer(Modifier.height(10.dp))

            when {
                isLoading && packs.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                }

                errorMessage != null && packs.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyPlaceholder(
                            icon = AppIcons.Warning,
                            title = "查询表情包失败",
                            subtitle = errorMessage,
                            primaryButton = {
                                Button(
                                    onClick = { refreshNonce += 1 },
                                    modifier = Modifier.testTag("sticker_store_retry_btn")
                                ) {
                                    Text("重试")
                                }
                            }
                        )
                    }
                }

                packs.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyPlaceholder(
                            icon = AppIcons.Mood,
                            title = if (hasActiveFilter) "没有找到匹配的表情包" else "暂无已收录表情包",
                            subtitle = if (hasActiveFilter) "可尝试切换筛选方式或更换关键词" else null,
                            primaryButton = if (hasActiveFilter) {
                                {
                                    FilledTonalButton(
                                        onClick = {
                                            searchQuery = ""
                                            myCreatedOnly = false
                                            searchMode = StickerSearchMode.NAME
                                        },
                                        modifier = Modifier.testTag("sticker_store_reset_filter_btn")
                                    ) {
                                        Text("查看全部")
                                    }
                                }
                            } else null
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(packs, key = { it.id }) { pack ->
                            val isAdded = pack.id in localAddedIds
                            val isAdding = pack.id in addingPackIds

                            StickerDirectoryPackCard(
                                pack = pack,
                                directoryRepository = directoryRepository,
                                isAdded = isAdded,
                                isAdding = isAdding,
                                onCardClick = {
                                    StickerDetailActivity.start(
                                        context = context,
                                        packId = pack.id,
                                        token = token,
                                        currentUserId = currentUserId
                                    )
                                },
                                onAuthorClick = {
                                    val uid = pack.author.userId?.trim().orEmpty()
                                    if (uid.isNotEmpty()) {
                                        searchMode = StickerSearchMode.AUTHOR_ID
                                        searchQuery = uid
                                    } else if (pack.author.name.isNotBlank()) {
                                        searchMode = StickerSearchMode.AUTHOR_NAME
                                        searchQuery = pack.author.name
                                    }
                                },
                                onAddClick = {
                                    if (isAdded || isAdding) return@StickerDirectoryPackCard
                                    addingPackIds = addingPackIds + pack.id
                                    scope.launch {
                                        expressionRepository.addStickerPack(token, pack.id)
                                            .onSuccess {
                                                addingPackIds = addingPackIds - pack.id
                                                localAddedIds = localAddedIds + pack.id
                                                Toast.makeText(
                                                    context,
                                                    "已添加「${pack.name}」",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                val cachedPreviews = directoryRepository
                                                    .getCachedPackStickers(pack.id)
                                                    .orEmpty()
                                                    .map { it.toStickerItem(pack.id) }
                                                onPackAdded(pack.toStickerPack(cachedPreviews))
                                            }
                                            .onFailure { err ->
                                                addingPackIds = addingPackIds - pack.id
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: "添加失败",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                    }
                                },
                                modifier = Modifier.animateItem()
                            )
                        }

                        item(key = "store_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingMore -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AppLoadingIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = "正在加载更多…",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    loadMoreError != null -> {
                                        TextButton(
                                            onClick = { scope.launch { performFetch(reset = false) } },
                                            modifier = Modifier.testTag("sticker_store_load_more_retry_btn")
                                        ) {
                                            Text("加载更多失败，点击重试")
                                        }
                                    }

                                    hasMore -> {
                                        TextButton(
                                            onClick = { scope.launch { performFetch(reset = false) } },
                                            modifier = Modifier.testTag("sticker_store_load_more_btn")
                                        ) {
                                            Text("加载更多 (${packs.size}/$totalCount)")
                                        }
                                    }

                                    else -> {
                                        Text(
                                            text = "已加载全部 ${packs.size} 个表情包",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun StickerDirectoryPackCard(
    pack: StickerDirectoryPack,
    directoryRepository: StickerDirectoryRepository,
    isAdded: Boolean,
    isAdding: Boolean,
    onCardClick: () -> Unit,
    onAuthorClick: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var previewItems by remember(pack.id) {
        mutableStateOf(directoryRepository.getCachedPackStickers(pack.id))
    }
    var previewFailed by remember(pack.id) { mutableStateOf(false) }

    LaunchedEffect(pack.id, pack.stickerCount) {
        if (previewItems != null || pack.stickerCount <= 0) return@LaunchedEffect
        directoryRepository.getPackStickers(pack.id)
            .onSuccess { items ->
                previewItems = items
                previewFailed = false
            }
            .onFailure {
                previewFailed = true
            }
    }

    val createdDate = remember(pack.createdAt) {
        pack.createdAt.substringBefore(' ').takeIf { it.isNotBlank() }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onCardClick)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .testTag("sticker_store_pack_${pack.id}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.name.ifBlank { "未命名表情包" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(3.dp))

                    val metaParts = buildList {
                        add("#${pack.id}")
                        if (pack.stickerCount > 0) add("${pack.stickerCount} 个表情")
                        if (createdDate != null) add(createdDate)
                    }
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val authorLabel = pack.author.name.ifBlank {
                        pack.author.userId?.let { "用户 $it" }.orEmpty()
                    }
                    if (authorLabel.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onAuthorClick)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("sticker_store_author_${pack.id}")
                        ) {
                            Icon(
                                imageVector = AppIcons.Person,
                                contentDescription = "按作者筛选",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = authorLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                if (isAdded) {
                    FilledTonalButton(
                        onClick = {},
                        enabled = false
                    ) {
                        Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("已添加")
                    }
                } else {
                    Button(
                        onClick = onAddClick,
                        enabled = !isAdding,
                        modifier = Modifier.testTag("add_store_pack_btn_${pack.id}")
                    ) {
                        if (isAdding) {
                            AppLoadingIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加")
                        }
                    }
                }
            }

            if (pack.stickerCount > 0 && !previewFailed) {
                Spacer(Modifier.height(10.dp))
                AnimatedContent(
                    targetState = previewItems,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "sticker_preview_strip"
                ) { loadedItems ->
                    if (loadedItems == null) {
                        val placeholderCount = pack.stickerCount.coerceIn(1, MAX_PREVIEW_COUNT)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            repeat(placeholderCount) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                            }
                        }
                    } else if (loadedItems.isNotEmpty()) {
                        val displayItems = loadedItems.take(MAX_PREVIEW_COUNT)
                        val remaining = (pack.stickerCount.coerceAtLeast(loadedItems.size) - displayItems.size)
                            .coerceAtLeast(0)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            displayItems.forEach { sticker ->
                                StickerPreviewThumbnail(
                                    sticker = sticker,
                                    fallbackDescription = pack.name,
                                    context = context
                                )
                            }
                            if (remaining > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "+$remaining",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun StickerPreviewThumbnail(
    sticker: StickerDirectoryPreviewItem,
    fallbackDescription: String,
    context: android.content.Context
) {
    val resolvedUrl = resolveStickerUrl(sticker.url)
    val request = remember(resolvedUrl) {
        ImageRequest.Builder(context)
            .data(resolvedUrl)
            .apply {
                if (resolvedUrl.contains("jwznb.com")) {
                    setHeader("Referer", "https://myapp.jwznb.com")
                }
            }
            .crossfade(true)
            .build()
    }
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = sticker.name.ifBlank { fallbackDescription },
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            contentScale = ContentScale.Fit
        )
    }
}
