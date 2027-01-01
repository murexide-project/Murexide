package com.juhao.murexide.ui.chatsearch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.AppSearchBar
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.components.CapsuleTabBar
import com.juhao.murexide.ui.components.CodeSyntaxHighlighter
import com.juhao.murexide.ui.components.MediaViewerItem
import com.juhao.murexide.ui.components.MediaViewerPagination
import com.juhao.murexide.ui.components.StyledScaffold
import com.juhao.murexide.ui.components.SyntaxPalette
import com.juhao.murexide.ui.components.imageMediaItem
import com.juhao.murexide.ui.components.showMediaViewer
import com.juhao.murexide.ui.components.videoMediaItem
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.ui.theme.UiState
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSearchScreen(
    chatName: String,
    viewModel: ChatSearchViewModel,
    onBack: () -> Unit,
    onOpenMessage: (msgId: String, msgSeq: Long) -> Unit,
    chatId: String = "",
    chatType: Int = 1
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current

    var showTimeSheet by remember { mutableStateOf(false) }
    var showCustomDateRangePicker by remember { mutableStateOf(false) }
    var showSenderSheet by remember { mutableStateOf(false) }

    val codeHighlightEnabled by UiState.codeHighlightEnabled
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    LaunchedEffect(listState) {
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last to listState.layoutInfo.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (total > 0 && last >= total - 4) {
                    viewModel.loadMore()
                }
            }
    }

    // Scroll back to top whenever filter criteria or keyword changes
    LaunchedEffect(
        state.keyword,
        state.category,
        state.timePreset,
        state.customStartMillis,
        state.customEndMillis,
        state.selectedSenders
    ) {
        if (listState.firstVisibleItemIndex > 0) {
            listState.scrollToItem(0)
        }
    }

    val mediaGalleryEntries by remember(state.results) {
        derivedStateOf {
            state.results.mapNotNull { msg ->
                msg.toMediaViewerItemOrNull()?.let { item -> msg.msgId to item }
            }
        }
    }

    val hasNonKeywordFilter = state.category != SearchCategoryFilter.ALL ||
        state.timePreset != SearchTimePreset.ANY ||
        state.selectedSenders.isNotEmpty()

    val timeChipLabel = remember(state.timePreset, state.customStartMillis, state.customEndMillis) {
        formatSearchTimeLabel(state.timePreset, state.customStartMillis, state.customEndMillis)
    }

    StyledScaffold(
        title = { Text("搜索聊天记录") },
        subtitle = if (chatName.isNotBlank()) {
            {
                Text(
                    text = chatName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            null
        },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("chat_search_back_button")
            ) {
                AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
            }
        },
        extraContent = {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                AppSearchBar(
                    query = state.keyword,
                    onQueryChange = viewModel::onKeywordChange,
                    placeholder = "搜索历史",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("chat_search_input")
                )

                CapsuleTabBar(
                    tabs = SearchCategoryFilter.entries.map { it.label },
                    selectedTabIndex = state.category.ordinal,
                    onTabSelected = { index ->
                        SearchCategoryFilter.entries.getOrNull(index)?.let(viewModel::setCategory)
                    },
                    modifier = Modifier
                        .padding(top = 8.dp, start = 12.dp, end = 12.dp)
                        .testTag("chat_search_category_tabs")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = state.timePreset != SearchTimePreset.ANY,
                        onClick = { showTimeSheet = true },
                        label = {
                            Text(
                                text = timeChipLabel,
                                maxLines = 1
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = AppIcons.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = AppIcons.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("chat_search_time_filter_chip")
                    )

                    val selectedSenders = state.selectedSenders
                    val senderChipLabel = remember(selectedSenders, chatType) {
                        when (selectedSenders.size) {
                            0 -> if (chatType == 2) "按群成员筛选" else "按发送用户筛选"
                            1 -> {
                                val first = selectedSenders.first()
                                val prefix = if (chatType == 2) "成员" else "用户"
                                "$prefix: ${first.name.ifBlank { first.userId }}"
                            }
                            else -> {
                                val first = selectedSenders.first()
                                "${first.name.ifBlank { first.userId }} 等 ${selectedSenders.size} 人"
                            }
                        }
                    }
                    FilterChip(
                        selected = selectedSenders.isNotEmpty(),
                        onClick = { showSenderSheet = true },
                        label = {
                            Text(
                                text = senderChipLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp)
                            )
                        },
                        leadingIcon = {
                            val singleSender = selectedSenders.singleOrNull()
                            if (singleSender != null && singleSender.avatarUrl.isNotBlank()) {
                                Avatar(
                                    url = singleSender.avatarUrl,
                                    size = 20.dp,
                                    alwaysCircle = true
                                )
                            } else {
                                Icon(
                                    imageVector = if (selectedSenders.size > 1) AppIcons.Group else AppIcons.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = AppIcons.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("chat_search_sender_filter_chip")
                    )

                    AnimatedVisibility(
                        visible = hasNonKeywordFilter,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = viewModel::clearAllFilters,
                            label = { Text("重置筛选") },
                            leadingIcon = {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = "重置筛选",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("chat_search_reset_filters_chip")
                        )
                    }
                }
            }
        }
    ) { padding ->
        when {
            !state.hasActiveQueryOrFilter -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    SearchGuidanceEmptyState(
                        isGroupChat = chatType == 2,
                        onSelectFileFilter = { viewModel.setCategory(SearchCategoryFilter.FILE) },
                        onSelectMediaFilter = { viewModel.setCategory(SearchCategoryFilter.MEDIA) },
                        onOpenTimeFilter = { showTimeSheet = true },
                        onOpenSenderFilter = { showSenderSheet = true }
                    )
                }
            }

            state.isLoading && state.results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CenterLoading(scannedCount = state.scannedMessageCount)
                }
            }

            state.error != null && state.results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CenterError(
                        message = state.error ?: "搜索失败",
                        onRetry = viewModel::retry
                    )
                }
            }

            state.results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    EmptySearchResultState(
                        scannedCount = state.scannedMessageCount,
                        isScanningHistory = state.isScanningHistory,
                        hasMore = state.hasMore,
                        hasFilters = hasNonKeywordFilter,
                        onScanDeeper = viewModel::loadMore,
                        onResetFilters = viewModel::clearAllFilters
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("chat_search_results_list"),
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding() + 4.dp,
                        bottom = padding.calculateBottomPadding() + 24.dp,
                        start = 12.dp,
                        end = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "__search_summary_header__") {
                        SearchSummaryHeader(
                            resultCount = state.results.size,
                            scannedCount = state.scannedMessageCount,
                            isScanningHistory = state.isScanningHistory
                        )
                    }

                    items(state.results, key = { it.msgId }) { message ->
                        SearchResultCard(
                            message = message,
                            keyword = state.keyword,
                            codeHighlightEnabled = codeHighlightEnabled,
                            isDarkTheme = isDarkTheme,
                            onClick = { onOpenMessage(message.msgId, message.msgSeq) },
                            onMediaClick = {
                                val galleryList = mediaGalleryEntries
                                val clickedIndex = galleryList.indexOfFirst { it.first == message.msgId }
                                if (clickedIndex >= 0) {
                                    val viewerItems = galleryList.map { it.second }
                                    val pagination = if (
                                        chatId.isNotBlank() &&
                                        state.keyword.isBlank() &&
                                        state.selectedSenders.isEmpty() &&
                                        state.timePreset == SearchTimePreset.ANY
                                    ) {
                                        MediaViewerPagination(chatId = chatId, chatType = chatType)
                                    } else {
                                        null
                                    }
                                    showMediaViewer(
                                        context = context,
                                        items = viewerItems,
                                        initialIndex = clickedIndex,
                                        pagination = pagination
                                    )
                                } else {
                                    onOpenMessage(message.msgId, message.msgSeq)
                                }
                            }
                        )
                    }

                    item(key = "__search_footer__") {
                        SearchPaginationFooter(
                            isLoadingMore = state.isLoadingMore || state.isScanningHistory,
                            hasMore = state.hasMore,
                            onLoadMore = viewModel::loadMore
                        )
                    }
                }
            }
        }
    }

    if (showTimeSheet) {
        TimeRangeFilterSheet(
            currentPreset = state.timePreset,
            customStartMillis = state.customStartMillis,
            customEndMillis = state.customEndMillis,
            onSelectPreset = viewModel::setTimePreset,
            onOpenCustomPicker = { showCustomDateRangePicker = true },
            onDismiss = { showTimeSheet = false }
        )
    }

    if (showCustomDateRangePicker) {
        CustomDateRangePickerDialog(
            initialStartLocalMillis = state.customStartMillis,
            initialEndLocalMillis = state.customEndMillis,
            onConfirmUtcRange = viewModel::setCustomDateRange,
            onDismiss = { showCustomDateRangePicker = false }
        )
    }

    if (showSenderSheet) {
        SenderFilterBottomSheet(
            isGroupChat = chatType == 2,
            senders = state.availableSenders,
            selectedSenders = state.selectedSenders,
            isLoadingSenders = state.isLoadingSenders,
            onSearchGroupMembers = viewModel::searchGroupMembers,
            onToggleSender = viewModel::toggleSelectedSender,
            onClearSenders = viewModel::clearSelectedSenders,
            onDismiss = { showSenderSheet = false }
        )
    }
}

@Composable
private fun SearchSummaryHeader(
    resultCount: Int,
    scannedCount: Int,
    isScanningHistory: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = if (scannedCount > 0) {
                "找到 $resultCount 条消息 · 已检索 $scannedCount 条历史记录"
            } else {
                "找到 $resultCount 条消息"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isScanningHistory) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppLoadingIndicator(Modifier.size(14.dp))
                Text(
                    text = "深度检索中",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    message: MessageItem,
    keyword: String,
    codeHighlightEnabled: Boolean,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    onMediaClick: () -> Unit
) {
    val context = LocalContext.current
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer

    val isFileMessage = remember(message.msgId, message.contentType, message.fileName, message.fileUrl) {
        ChatSearchMatcher.isFileMessage(message)
    }
    val codePreview = remember(message.msgId, message.content, message.contentType, message.fileName) {
        ChatSearchMatcher.extractCodePreview(message)
    }
    val primaryImageUrl = remember(message.msgId, message.imageUrl, message.content) {
        ChatSearchMatcher.extractPrimaryImageUrl(message)
    }
    val videoUrl = message.videoUrl?.takeIf { it.isNotBlank() }
    val isVideoMedia = videoUrl != null || message.contentType == MessageItem.CONTENT_TYPE_VIDEO
    val mediaPreviewUrl = videoUrl ?: primaryImageUrl

    val bodyText = remember(message, codePreview, isFileMessage) {
        buildMessageDisplaySummary(
            message = message,
            hasDedicatedCodeCard = codePreview != null,
            hasDedicatedFileCard = isFileMessage
        )
    }

    val highlightedBody = remember(bodyText, keyword, highlightBg, highlightFg) {
        if (bodyText.isBlank()) {
            AnnotatedString("")
        } else {
            buildContextSnippetAnnotatedString(
                fullText = bodyText,
                keyword = keyword,
                highlightBg = highlightBg,
                highlightFg = highlightFg
            )
        }
    }

    val typeBadge = remember(message.contentType, isFileMessage, codePreview, isVideoMedia, primaryImageUrl) {
        resolveMessageTypeBadge(
            message = message,
            isFileMessage = isFileMessage,
            codeLanguage = codePreview?.first,
            isVideoMedia = isVideoMedia,
            hasImage = primaryImageUrl != null
        )
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_result_card_${message.msgId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Avatar(
                url = message.senderAvatar,
                size = 42.dp
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = message.senderName.ifBlank { message.senderId.ifBlank { "未知用户" } },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (typeBadge != null) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                        ) {
                            Text(
                                text = typeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Text(
                        text = formatSearchTimestamp(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (highlightedBody.isNotEmpty()) {
                    Text(
                        text = highlightedBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isFileMessage) {
                    SearchFilePreviewBox(
                        fileName = message.fileName?.takeIf { it.isNotBlank() }
                            ?: message.content.trim().removePrefix("[文件]").trim().ifBlank { "未命名文件" },
                        fileSize = message.fileSize,
                        keyword = keyword,
                        highlightBg = highlightBg,
                        highlightFg = highlightFg
                    )
                }

                if (codePreview != null) {
                    val (langLabel, rawCode) = codePreview
                    SearchCodePreviewBox(
                        language = langLabel,
                        code = rawCode,
                        keyword = keyword,
                        codeHighlightEnabled = codeHighlightEnabled,
                        isDarkTheme = isDarkTheme,
                        highlightBg = highlightBg,
                        highlightFg = highlightFg
                    )
                }

                if (mediaPreviewUrl != null) {
                    SearchMediaPreviewThumbnail(
                        context = context,
                        mediaUrl = mediaPreviewUrl,
                        isVideo = isVideoMedia,
                        onClick = onMediaClick
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchCodePreviewBox(
    language: String,
    code: String,
    keyword: String,
    codeHighlightEnabled: Boolean,
    isDarkTheme: Boolean,
    highlightBg: Color,
    highlightFg: Color
) {
    val snippetWindow = remember(code, keyword) {
        extractCodeContextLines(code = code, keyword = keyword, maxLines = 6)
    }
    val totalLines = remember(code) {
        if (code.isEmpty()) 0 else code.count { it == '\n' } + 1
    }

    val annotatedCode = remember(
        snippetWindow,
        language,
        keyword,
        codeHighlightEnabled,
        isDarkTheme,
        highlightBg,
        highlightFg
    ) {
        buildAnnotatedString {
            append(snippetWindow)
            if (codeHighlightEnabled && snippetWindow.isNotEmpty()) {
                val palette = SyntaxPalette.forTheme(isDarkTheme)
                val spans = CodeSyntaxHighlighter.getSpans(snippetWindow, language)
                for (span in spans) {
                    val s = span.start.coerceIn(0, snippetWindow.length)
                    val e = span.end.coerceIn(s, snippetWindow.length)
                    if (e > s) {
                        addStyle(palette.styleFor(span.kind), s, e)
                    }
                }
            }
            applyKeywordHighlightSpans(
                text = snippetWindow,
                keyword = keyword,
                highlightBg = highlightBg,
                highlightFg = highlightFg
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = AppIcons.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = language.ifBlank { "CODE" },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                if (totalLines > 0) {
                    Text(
                        text = "$totalLines 行",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
            if (annotatedCode.isNotEmpty()) {
                Text(
                    text = annotatedCode,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchFilePreviewBox(
    fileName: String,
    fileSize: Long?,
    keyword: String,
    highlightBg: Color,
    highlightFg: Color
) {
    val ext = remember(fileName) {
        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    }
    val fileIcon = remember(ext) {
        when (ext) {
            "pdf" -> AppIcons.PictureAsPdf
            "zip", "rar", "7z", "tar", "gz", "apk", "aab" -> AppIcons.FolderZip
            "mp3", "wav", "flac", "ogg", "m4a", "aac" -> AppIcons.AudioFile
            "mp4", "mkv", "mov", "avi", "webm" -> AppIcons.VideoFile
            "png", "jpg", "jpeg", "webp", "gif", "svg" -> AppIcons.Image
            "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "rs", "go", "json", "xml", "html", "css", "sql", "sh" -> AppIcons.Code
            else -> AppIcons.InsertDriveFile
        }
    }
    val highlightedName = remember(fileName, keyword, highlightBg, highlightFg) {
        buildAnnotatedString {
            append(fileName)
            applyKeywordHighlightSpans(
                text = fileName,
                keyword = keyword,
                highlightBg = highlightBg,
                highlightFg = highlightFg
            )
        }
    }
    val subtitle = remember(ext, fileSize) {
        buildList {
            if (ext.isNotBlank()) add(ext.uppercase(Locale.ROOT))
            formatSearchFileSize(fileSize)?.let { add(it) }
        }.joinToString(" · ").ifBlank { "文件附件" }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fileIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = highlightedName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatSearchFileSize(bytes: Long?): String? {
    val size = bytes?.takeIf { it > 0L } ?: return null
    return when {
        size < 1024L -> "$size B"
        size < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", size / 1024.0)
        size < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", size / (1024.0 * 1024.0 * 1024.0))
    }
}

@Composable
private fun SearchMediaPreviewThumbnail(
    context: android.content.Context,
    mediaUrl: String,
    isVideo: Boolean,
    onClick: () -> Unit
) {
    val imageRequest = remember(mediaUrl, isVideo) {
        ImageRequest.Builder(context)
            .data(mediaUrl)
            .crossfade(true)
            .apply {
                if (isVideo) {
                    videoFrameMillis(1_000L)
                }
                if (mediaUrl.contains("jwznb.com")) {
                    setHeader("Referer", "https://myapp.jwznb.com")
                }
            }
            .build()
    }

    Box(
        modifier = Modifier
            .size(width = 124.dp, height = 84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = if (isVideo) "视频预览" else "图片预览",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (isVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.PlayCircle,
                    contentDescription = "播放视频",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchPaginationFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoadingMore -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLoadingIndicator(Modifier.size(20.dp))
                    Text(
                        text = "正在继续检索更早的历史记录…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            hasMore -> {
                TextButton(
                    onClick = onLoadMore,
                    modifier = Modifier.testTag("chat_search_load_more_button")
                ) {
                    Icon(
                        imageVector = AppIcons.History,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("继续深度检索更早消息")
                }
            }

            else -> {
                Text(
                    text = "已检索完当前会话历史消息",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchGuidanceEmptyState(
    isGroupChat: Boolean,
    onSelectFileFilter: () -> Unit,
    onSelectMediaFilter: () -> Unit,
    onOpenTimeFilter: () -> Unit,
    onOpenSenderFilter: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(30.dp)
            )
        }

        Text(
            text = "搜索或筛选完整历史消息",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = "输入关键词检索全文，或直接使用快捷条件浏览文件附件、图片视频、特定日期与指定成员的发言",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            AssistChip(
                onClick = onSelectFileFilter,
                label = { Text("查看文件消息") },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.AttachFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("quick_filter_file_chip")
            )
            AssistChip(
                onClick = onSelectMediaFilter,
                label = { Text("图片与视频") },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Image,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("quick_filter_media_chip")
            )
            AssistChip(
                onClick = onOpenTimeFilter,
                label = { Text("选择日期范围") },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("quick_filter_time_chip")
            )
            AssistChip(
                onClick = onOpenSenderFilter,
                label = { Text(if (isGroupChat) "按群成员查找" else "按发送用户查找") },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Person,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier.testTag("quick_filter_sender_chip")
            )
        }
    }
}

@Composable
private fun EmptySearchResultState(
    scannedCount: Int,
    isScanningHistory: Boolean,
    hasMore: Boolean,
    hasFilters: Boolean,
    onScanDeeper: () -> Unit,
    onResetFilters: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = AppIcons.Inbox,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(42.dp)
        )
        Text(
            text = if (isScanningHistory) "正在深度检索历史消息…" else "暂未找到匹配的消息",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (scannedCount > 0) {
            Text(
                text = "当前已检索 $scannedCount 条会话记录",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isScanningHistory) {
            Spacer(Modifier.height(4.dp))
            AppLoadingIndicator(Modifier.size(24.dp))
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasMore) {
                    OutlinedButton(
                        onClick = onScanDeeper,
                        modifier = Modifier.testTag("empty_state_scan_deeper_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.History,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("继续向更早历史检索")
                    }
                }
                if (hasFilters) {
                    TextButton(
                        onClick = onResetFilters,
                        modifier = Modifier.testTag("empty_state_reset_filters_button")
                    ) {
                        Text("清除筛选条件")
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterLoading(scannedCount: Int) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppLoadingIndicator()
        Text(
            text = if (scannedCount > 0) {
                "正在检索消息（已扫描 $scannedCount 条）…"
            } else {
                "正在检索历史消息…"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CenterError(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.testTag("chat_search_retry_button")
        ) {
            Text("重试")
        }
    }
}

private fun MessageItem.toMediaViewerItemOrNull(): MediaViewerItem? {
    val video = videoUrl?.takeIf { it.isNotBlank() }
    if (video != null) {
        return videoMediaItem(
            url = video,
            messageId = msgId.takeIf { it.isNotBlank() },
            sequence = msgSeq.takeIf { it > 0L }
        )
    }
    val img = ChatSearchMatcher.extractPrimaryImageUrl(this)
    if (!img.isNullOrBlank()) {
        return imageMediaItem(
            url = img,
            messageId = msgId.takeIf { it.isNotBlank() },
            sequence = msgSeq.takeIf { it > 0L }
        )
    }
    return null
}

private fun resolveMessageTypeBadge(
    message: MessageItem,
    isFileMessage: Boolean,
    codeLanguage: String?,
    isVideoMedia: Boolean,
    hasImage: Boolean
): String? = when {
    isFileMessage -> "文件"
    message.contentType == MessageItem.CONTENT_TYPE_A2UI -> "A2UI"
    message.contentType == MessageItem.CONTENT_TYPE_HTML -> "HTML"
    codeLanguage != null -> "代码"
    isVideoMedia -> "视频"
    hasImage -> "图片"
    message.contentType == MessageItem.CONTENT_TYPE_MARKDOWN -> "Markdown"
    message.contentType == MessageItem.CONTENT_TYPE_POST -> "文章"
    message.contentType == MessageItem.CONTENT_TYPE_AUDIO -> "语音"
    else -> null
}

private fun buildMessageDisplaySummary(
    message: MessageItem,
    hasDedicatedCodeCard: Boolean,
    hasDedicatedFileCard: Boolean
): String {
    if (hasDedicatedFileCard) return ""
    return when (message.contentType) {
        MessageItem.CONTENT_TYPE_A2UI -> ""
        MessageItem.CONTENT_TYPE_HTML -> {
            if (hasDedicatedCodeCard) "" else message.content.trim()
        }
        MessageItem.CONTENT_TYPE_TEXT,
        MessageItem.CONTENT_TYPE_MARKDOWN -> {
            val raw = message.content.trim()
            if (!hasDedicatedCodeCard) {
                raw
            } else {
                // Keep surrounding explanation text outside fenced code blocks so both explanation and code are visible
                stripFencedCodeBlocks(raw)
            }
        }
        MessageItem.CONTENT_TYPE_IMAGE -> {
            message.content.trim().takeIf {
                it.isNotBlank() && it != "[图片]" && !it.startsWith("http", ignoreCase = true)
            }.orEmpty()
        }
        MessageItem.CONTENT_TYPE_VIDEO -> {
            message.content.trim().takeIf {
                it.isNotBlank() && it != "[视频]" && !it.startsWith("http", ignoreCase = true)
            }.orEmpty()
        }
        MessageItem.CONTENT_TYPE_FILE -> {
            val name = message.fileName.orEmpty().ifBlank { message.content.trim() }
            if (hasDedicatedCodeCard || hasDedicatedFileCard) "" else "[文件] $name".trim()
        }
        MessageItem.CONTENT_TYPE_POST -> {
            buildString {
                if (!message.postTitle.isNullOrBlank()) {
                    append(message.postTitle.trim())
                }
                if (!message.postContent.isNullOrBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(message.postContent.trim())
                }
                if (isEmpty() && message.content.isNotBlank()) {
                    append(message.content.trim())
                }
            }
        }
        MessageItem.CONTENT_TYPE_AUDIO -> "[语音消息]"
        MessageItem.CONTENT_TYPE_STICKER -> "[表情]"
        else -> message.getDisplayContent().trim()
    }
}

private val fencedBlockStripRegex = Regex("""```[\s\S]*?```""")

private fun stripFencedCodeBlocks(markdown: String): String {
    if (!markdown.contains("```")) return markdown
    return fencedBlockStripRegex.replace(markdown, "")
        .lines()
        .map { it.trimEnd() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .trim()
}

private fun extractCodeContextLines(
    code: String,
    keyword: String,
    maxLines: Int
): String {
    val lines = code.lines()
    if (lines.size <= maxLines) return code.trimEnd()
    val tokens = keyword.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val firstMatchLine = if (tokens.isEmpty()) {
        0
    } else {
        lines.indexOfFirst { line ->
            tokens.any { token -> line.contains(token, ignoreCase = true) }
        }.coerceAtLeast(0)
    }
    val startLine = (firstMatchLine - 1).coerceAtLeast(0)
        .coerceAtMost((lines.size - maxLines).coerceAtLeast(0))
    val slice = lines.subList(startLine, (startLine + maxLines).coerceAtMost(lines.size))
    return buildString {
        if (startLine > 0) {
            append("// …\n")
        }
        append(slice.joinToString("\n"))
    }
}

private fun buildContextSnippetAnnotatedString(
    fullText: String,
    keyword: String,
    highlightBg: Color,
    highlightFg: Color
): AnnotatedString {
    val normalized = fullText.replace("\r\n", "\n").trim()
    if (normalized.isEmpty()) return AnnotatedString("")

    val tokens = keyword.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val windowText = if (tokens.isEmpty() || normalized.length <= 220) {
        normalized
    } else {
        val earliestMatch = tokens
            .mapNotNull { token ->
                val idx = normalized.indexOf(token, ignoreCase = true)
                if (idx >= 0) idx else null
            }
            .minOrNull() ?: 0

        if (earliestMatch <= 72) {
            normalized.take(260) + if (normalized.length > 260) "…" else ""
        } else {
            val start = (earliestMatch - 64).coerceAtLeast(0)
            val end = (earliestMatch + 196).coerceAtMost(normalized.length)
            buildString {
                if (start > 0) append('…')
                append(normalized.substring(start, end).trimStart())
                if (end < normalized.length) append('…')
            }
        }
    }

    return buildAnnotatedString {
        append(windowText)
        applyKeywordHighlightSpans(
            text = windowText,
            keyword = keyword,
            highlightBg = highlightBg,
            highlightFg = highlightFg
        )
    }
}

private fun AnnotatedString.Builder.applyKeywordHighlightSpans(
    text: String,
    keyword: String,
    highlightBg: Color,
    highlightFg: Color
) {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty() || text.isEmpty()) return
    val tokens = trimmed.split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase(Locale.ROOT) }

    val highlightStyle = SpanStyle(
        background = highlightBg,
        color = highlightFg,
        fontWeight = FontWeight.SemiBold
    )

    for (token in tokens) {
        var searchFrom = 0
        while (searchFrom < text.length) {
            val idx = text.indexOf(token, startIndex = searchFrom, ignoreCase = true)
            if (idx < 0) break
            val end = (idx + token.length).coerceAtMost(text.length)
            if (end > idx) {
                addStyle(highlightStyle, idx, end)
            }
            searchFrom = end
        }
    }
}

private fun formatSearchTimestamp(timestamp: Long): String {
    val ms = ChatSearchMatcher.normalizeTimestampMs(timestamp)
    if (ms <= 0L) return ""
    val nowCal = Calendar.getInstance()
    val msgCal = Calendar.getInstance().apply { timeInMillis = ms }
    val sameYear = nowCal.get(Calendar.YEAR) == msgCal.get(Calendar.YEAR)
    val sameDay = sameYear && nowCal.get(Calendar.DAY_OF_YEAR) == msgCal.get(Calendar.DAY_OF_YEAR)
    val pattern = when {
        sameDay -> "HH:mm"
        sameYear -> "MM-dd HH:mm"
        else -> "yyyy-MM-dd HH:mm"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}
