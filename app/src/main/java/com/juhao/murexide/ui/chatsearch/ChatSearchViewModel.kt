package com.juhao.murexide.ui.chatsearch

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.repository.GroupMemberRepository
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.repository.toMessageItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.coroutineContext

enum class SearchCategoryFilter(val label: String) {
    ALL("全部"),
    TEXT("文本"),
    FILE("文件"),
    MEDIA("媒体")
}

enum class SearchTimePreset(val label: String) {
    ANY("不限时间"),
    TODAY("今天"),
    LAST_7_DAYS("近 7 天"),
    LAST_30_DAYS("近 30 天"),
    LAST_180_DAYS("近半年"),
    CUSTOM("自定义范围")
}

@Immutable
data class SearchSenderOption(
    val userId: String,
    val name: String,
    val avatarUrl: String,
    val roleLabel: String? = null
)

@Immutable
data class ChatSearchUiState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isScanningHistory: Boolean = false,
    val keyword: String = "",
    val category: SearchCategoryFilter = SearchCategoryFilter.ALL,
    val timePreset: SearchTimePreset = SearchTimePreset.ANY,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val selectedSenders: List<SearchSenderOption> = emptyList(),
    val availableSenders: List<SearchSenderOption> = emptyList(),
    val isLoadingSenders: Boolean = false,
    val results: List<MessageItem> = emptyList(),
    val scannedMessageCount: Int = 0,
    val error: String? = null,
    val hasMore: Boolean = false
) {
    val hasActiveQueryOrFilter: Boolean
        get() = keyword.isNotBlank() ||
            category != SearchCategoryFilter.ALL ||
            timePreset != SearchTimePreset.ANY ||
            selectedSenders.isNotEmpty()
}

internal object ChatSearchMatcher {
    private val codeExtensions = setOf(
        "kt", "kts", "java", "py", "js", "mjs", "cjs", "jsx", "ts", "tsx",
        "c", "h", "cpp", "cc", "cxx", "hpp", "cs", "rs", "go", "swift",
        "dart", "lua", "sh", "bash", "zsh", "ps1", "bat", "sql", "json",
        "jsonc", "jsonl", "xml", "html", "htm", "css", "scss", "less",
        "yaml", "yml", "toml", "ini", "properties", "rb", "php", "gradle",
        "patch", "diff", "vue", "svelte"
    )

    private val markdownImageRegex = Regex("""!\[[^\]]*]\((https?://[^)\s]+)\)""", RegexOption.IGNORE_CASE)
    private val htmlImageRegex = Regex("""<img\b[^>]*\bsrc\s*=\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
    private val fencedCodeLanguageRegex = Regex("""```([A-Za-z0-9_+.\-]*)""")

    fun normalizeTimestampMs(timestamp: Long): Long =
        if (timestamp in 1..999_999_999_999L) timestamp * 1000L else timestamp

    fun extractPrimaryImageUrl(message: MessageItem): String? {
        if (!message.imageUrl.isNullOrBlank()) return message.imageUrl
        val content = message.content
        if (content.isBlank()) return null
        return markdownImageRegex.find(content)?.groupValues?.getOrNull(1)
            ?: htmlImageRegex.find(content)?.groupValues?.getOrNull(1)
    }

    fun isMediaMessage(message: MessageItem): Boolean {
        if (message.isRecalled) return false
        if (message.contentType == MessageItem.CONTENT_TYPE_IMAGE ||
            message.contentType == MessageItem.CONTENT_TYPE_VIDEO
        ) {
            return true
        }
        if (!message.imageUrl.isNullOrBlank() || !message.videoUrl.isNullOrBlank()) {
            return true
        }
        return extractPrimaryImageUrl(message) != null
    }

    fun isFileMessage(message: MessageItem): Boolean {
        if (message.isRecalled) return false
        return message.contentType == MessageItem.CONTENT_TYPE_FILE ||
            !message.fileUrl.isNullOrBlank() ||
            !message.fileName.isNullOrBlank()
    }

    fun isCodeMessage(message: MessageItem): Boolean {
        if (message.isRecalled) return false
        if (isFileMessage(message)) return false
        if (message.contentType == MessageItem.CONTENT_TYPE_A2UI ||
            message.contentType == MessageItem.CONTENT_TYPE_HTML
        ) {
            return message.content.isNotBlank()
        }
        val text = message.content
        if (text.isBlank()) return false
        return text.contains("```") ||
            text.contains("~~~") ||
            text.contains("<pre", ignoreCase = true) ||
            text.contains("<code", ignoreCase = true)
    }

    fun extractCodePreview(message: MessageItem): Pair<String, String>? {
        if (isFileMessage(message)) return null
        if (message.contentType == MessageItem.CONTENT_TYPE_A2UI) {
            return "A2UI" to message.content.trim()
        }
        if (message.contentType == MessageItem.CONTENT_TYPE_HTML && !message.content.contains("```")) {
            return "HTML" to message.content.trim()
        }
        val text = message.content
        val fenceStart = text.indexOf("```")
        if (fenceStart >= 0) {
            val langMatch = fencedCodeLanguageRegex.find(text, fenceStart)
            val lang = langMatch?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT).orEmpty().ifBlank { "CODE" }
            val lineBreak = text.indexOf('\n', fenceStart + 3)
            if (lineBreak >= 0) {
                val fenceEnd = text.indexOf("```", lineBreak + 1).let { if (it < 0) text.length else it }
                val snippet = text.substring(lineBreak + 1, fenceEnd).trim()
                if (snippet.isNotEmpty()) return lang to snippet
            }
        }
        return if (isCodeMessage(message)) "CODE" to text.trim() else null
    }

    fun isTextMessage(message: MessageItem): Boolean {
        if (message.isRecalled) return false
        return when (message.contentType) {
            MessageItem.CONTENT_TYPE_TEXT,
            MessageItem.CONTENT_TYPE_MARKDOWN,
            MessageItem.CONTENT_TYPE_HTML,
            MessageItem.CONTENT_TYPE_A2UI -> message.content.isNotBlank()
            MessageItem.CONTENT_TYPE_POST ->
                !message.postTitle.isNullOrBlank() || !message.postContent.isNullOrBlank() || message.content.isNotBlank()
            else -> false
        }
    }

    fun matchesCategory(message: MessageItem, category: SearchCategoryFilter): Boolean = when (category) {
        SearchCategoryFilter.ALL -> !message.isRecalled && message.contentType != MessageItem.CONTENT_TYPE_TIP
        SearchCategoryFilter.TEXT -> isTextMessage(message)
        SearchCategoryFilter.FILE -> isFileMessage(message)
        SearchCategoryFilter.MEDIA -> isMediaMessage(message)
    }

    fun searchableBody(message: MessageItem): String = buildString {
        if (message.content.isNotBlank()) append(message.content)
        if (!message.fileName.isNullOrBlank()) {
            if (isNotEmpty()) append('\n')
            append(message.fileName)
        }
        if (!message.postTitle.isNullOrBlank()) {
            if (isNotEmpty()) append('\n')
            append(message.postTitle)
        }
        if (!message.postContent.isNullOrBlank()) {
            if (isNotEmpty()) append('\n')
            append(message.postContent)
        }
        if (!message.quoteMsgText.isNullOrBlank()) {
            if (isNotEmpty()) append('\n')
            append(message.quoteMsgText)
        }
        if (!message.cmdName.isNullOrBlank()) {
            if (isNotEmpty()) append('\n')
            append('/').append(message.cmdName)
        }
    }

    fun matchesKeyword(message: MessageItem, keyword: String): Boolean {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return true
        val haystack = searchableBody(message)
        if (haystack.isBlank()) return false
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        return tokens.all { token -> haystack.contains(token, ignoreCase = true) }
    }
}

class ChatSearchViewModel(
    private val token: String,
    private val chatId: String,
    private val chatType: Int,
    private val accountId: String = LocalCache.currentAccountId().orEmpty(),
    private val currentUserName: String = "",
    private val currentUserAvatar: String = "",
    private val repository: MessageRepository = MessageRepository(),
    private val groupMemberRepository: GroupMemberRepository = GroupMemberRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatSearchUiState())
    val uiState: StateFlow<ChatSearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var senderSearchJob: Job? = null

    private val messagePool = LinkedHashMap<String, MessageItem>()
    private val senderMap = LinkedHashMap<String, SearchSenderOption>()

    private var historyCursorMsgId: String? = null
    private var historyReachedEnd: Boolean = false
    private var serverTimeCursor: Long = 0L
    private var serverSearchExhausted: Boolean = false
    private var activeServerKeyword: String = ""

    init {
        viewModelScope.launch {
            preloadLocalDataAndMembers()
        }
    }

    private suspend fun preloadLocalDataAndMembers() {
        val resolvedAccountId = accountId.ifBlank { LocalCache.currentAccountId().orEmpty() }
        if (resolvedAccountId.isNotBlank()) {
            if (currentUserName.isNotBlank()) {
                registerSender(
                    SearchSenderOption(
                        userId = resolvedAccountId,
                        name = currentUserName,
                        avatarUrl = currentUserAvatar,
                        roleLabel = "我"
                    )
                )
            }
            val cachedSenders = LocalCache.getCachedConversationSenders(
                accountId = resolvedAccountId,
                chatId = chatId,
                chatType = chatType
            )
            cachedSenders.forEach { s ->
                if (s.senderId.isNotBlank()) {
                    registerSender(
                        SearchSenderOption(
                            userId = s.senderId,
                            name = s.name.ifBlank { s.senderId },
                            avatarUrl = s.avatarUrl
                        )
                    )
                }
            }
            val cachedMessages = LocalCache.getCachedConversationMessages(
                accountId = resolvedAccountId,
                chatId = chatId,
                chatType = chatType
            )
            ingestMessages(cachedMessages)
        }

        if (chatType == 2) {
            _uiState.update { it.copy(isLoadingSenders = true) }
            groupMemberRepository.getCachedMembers(chatId, 1)?.forEach { member ->
                registerSender(
                    SearchSenderOption(
                        userId = member.userId,
                        name = member.name.ifBlank { member.userId },
                        avatarUrl = member.avatarUrl,
                        roleLabel = roleLabelFor(member.permissionLevel)
                    )
                )
            }
            publishSenders()

            for (page in 1..3) {
                val res = groupMemberRepository.listMembers(
                    token = token,
                    groupId = chatId,
                    page = page,
                    size = 50
                ).getOrNull() ?: break
                res.forEach { member ->
                    registerSender(
                        SearchSenderOption(
                            userId = member.userId,
                            name = member.name.ifBlank { member.userId },
                            avatarUrl = member.avatarUrl,
                            roleLabel = roleLabelFor(member.permissionLevel)
                        )
                    )
                }
                if (res.size < 50) break
            }
            _uiState.update { it.copy(isLoadingSenders = false) }
            publishSenders()
        } else {
            publishSenders()
        }
    }

    fun searchGroupMembers(query: String) {
        if (chatType != 2 || query.isBlank()) return
        senderSearchJob?.cancel()
        senderSearchJob = viewModelScope.launch {
            delay(280)
            _uiState.update { it.copy(isLoadingSenders = true) }
            groupMemberRepository.listMembers(
                token = token,
                groupId = chatId,
                page = 1,
                size = 50,
                keywords = query.trim()
            ).onSuccess { list ->
                list.forEach { member ->
                    registerSender(
                        SearchSenderOption(
                            userId = member.userId,
                            name = member.name.ifBlank { member.userId },
                            avatarUrl = member.avatarUrl,
                            roleLabel = roleLabelFor(member.permissionLevel)
                        )
                    )
                }
                publishSenders()
            }
            _uiState.update { it.copy(isLoadingSenders = false) }
        }
    }

    fun onKeywordChange(keyword: String) {
        _uiState.update { it.copy(keyword = keyword, error = null) }
        triggerSearch(debounceMs = if (keyword.isBlank()) 0L else 320L, resetServerCursor = true)
    }

    fun setCategory(category: SearchCategoryFilter) {
        if (_uiState.value.category == category) return
        _uiState.update { it.copy(category = category, error = null) }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun setTimePreset(preset: SearchTimePreset) {
        _uiState.update {
            if (preset == SearchTimePreset.ANY) {
                it.copy(
                    timePreset = SearchTimePreset.ANY,
                    customStartMillis = null,
                    customEndMillis = null,
                    error = null
                )
            } else {
                it.copy(timePreset = preset, error = null)
            }
        }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun setCustomDateRange(startMillisUtc: Long?, endMillisUtc: Long?) {
        if (startMillisUtc == null && endMillisUtc == null) {
            setTimePreset(SearchTimePreset.ANY)
            return
        }
        val (localStart, localEnd) = normalizeUtcPickerRangeToLocalBounds(startMillisUtc, endMillisUtc)
        _uiState.update {
            it.copy(
                timePreset = SearchTimePreset.CUSTOM,
                customStartMillis = localStart,
                customEndMillis = localEnd,
                error = null
            )
        }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun toggleSelectedSender(sender: SearchSenderOption) {
        if (sender.userId.isBlank()) return
        _uiState.update { current ->
            val exists = current.selectedSenders.any { it.userId == sender.userId }
            val updated = if (exists) {
                current.selectedSenders.filterNot { it.userId == sender.userId }
            } else {
                current.selectedSenders + sender
            }
            current.copy(selectedSenders = updated, error = null)
        }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun clearSelectedSenders() {
        if (_uiState.value.selectedSenders.isEmpty()) return
        _uiState.update { it.copy(selectedSenders = emptyList(), error = null) }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(
                category = SearchCategoryFilter.ALL,
                timePreset = SearchTimePreset.ANY,
                customStartMillis = null,
                customEndMillis = null,
                selectedSenders = emptyList(),
                error = null
            )
        }
        triggerSearch(debounceMs = 0L, resetServerCursor = false)
    }

    fun retry() {
        triggerSearch(debounceMs = 0L, resetServerCursor = true)
    }

    private fun triggerSearch(debounceMs: Long, resetServerCursor: Boolean) {
        searchJob?.cancel()
        val snapshot = _uiState.value
        if (!snapshot.hasActiveQueryOrFilter) {
            _uiState.update {
                it.copy(
                    results = emptyList(),
                    isLoading = false,
                    isLoadingMore = false,
                    isScanningHistory = false,
                    hasMore = false,
                    error = null
                )
            }
            return
        }

        if (resetServerCursor || snapshot.keyword.trim() != activeServerKeyword) {
            activeServerKeyword = snapshot.keyword.trim()
            serverTimeCursor = 0L
            serverSearchExhausted = activeServerKeyword.isEmpty()
        }

        // Immediately reflect matches already in local cache + pool for zero-latency responsiveness!
        val immediateMatches = filterAndSortPool(snapshot)
        _uiState.update {
            it.copy(
                results = immediateMatches,
                isLoading = immediateMatches.isEmpty(),
                isScanningHistory = true,
                scannedMessageCount = messagePool.size,
                error = null
            )
        }

        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            executeMultiSourceFetch(
                maxServerPages = INITIAL_SERVER_PAGES,
                maxHistoryPages = INITIAL_HISTORY_SCAN_PAGES,
                targetMinResults = TARGET_INITIAL_RESULTS,
                isLoadMore = false
            )
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (!state.hasActiveQueryOrFilter || state.isLoading || state.isLoadingMore || state.isScanningHistory || !state.hasMore) {
            return
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true, isScanningHistory = true, error = null) }
            executeMultiSourceFetch(
                maxServerPages = LOAD_MORE_SERVER_PAGES,
                maxHistoryPages = LOAD_MORE_HISTORY_SCAN_PAGES,
                targetMinResults = state.results.size + PAGE_INCREMENT_TARGET,
                isLoadMore = true
            )
        }
    }

    private suspend fun executeMultiSourceFetch(
        maxServerPages: Int,
        maxHistoryPages: Int,
        targetMinResults: Int,
        isLoadMore: Boolean
    ) {
        var lastError: Throwable? = null
        val currentState = _uiState.value
        val keyword = currentState.keyword.trim()
        val (startBoundMs, _) = resolveTimeBounds(currentState)

        // 1. Server keyword search pagination (when keyword is provided)
        if (keyword.isNotEmpty() && !serverSearchExhausted) {
            var serverPagesFetched = 0
            while (serverPagesFetched < maxServerPages && !serverSearchExhausted) {
                coroutineContext.ensureActive()
                val res = repository.searchMessages(
                    token = token,
                    chatId = chatId,
                    chatType = chatType,
                    keyword = keyword,
                    pageSize = SERVER_PAGE_SIZE,
                    timeCursor = serverTimeCursor
                )
                serverPagesFetched++
                res.fold(
                    onSuccess = { page ->
                        if (page.items.isEmpty()) {
                            serverSearchExhausted = true
                        } else {
                            val mapped = page.items
                                .map { it.toMessageItem(chatId, chatType) }
                                .filter { it.msgId.isNotBlank() }
                            ingestMessages(mapped)

                            val minRawTime = page.items.mapNotNull { item ->
                                listOf(item.sendTime, item.timestamp, item.time).firstOrNull { it > 0L }
                            }.minOrNull()

                            if (minRawTime == null || (serverTimeCursor > 0L && minRawTime >= serverTimeCursor)) {
                                serverSearchExhausted = true
                            } else {
                                serverTimeCursor = (minRawTime - 1L).coerceAtLeast(1L)
                                if (startBoundMs != null &&
                                    ChatSearchMatcher.normalizeTimestampMs(minRawTime) < startBoundMs
                                ) {
                                    serverSearchExhausted = true
                                }
                            }
                            publishFilteredResults(keepLoading = true)
                        }
                    },
                    onFailure = { err ->
                        lastError = err
                        serverSearchExhausted = true
                    }
                )
                if (_uiState.value.results.size >= targetMinResults) break
            }
        }

        // 2. Deep conversation history scanning (/v1/msg/list-message) for complete results
        //    (covers code blocks, Markdown/HTML/A2UI, media, user filter, date range, and unindexed text!)
        var historyPagesScanned = 0
        while (!historyReachedEnd && historyPagesScanned < maxHistoryPages) {
            coroutineContext.ensureActive()
            if (_uiState.value.results.size >= targetMinResults && historyPagesScanned >= 1) {
                break
            }
            val listResult = repository.getMessageList(
                token = token,
                chatId = chatId,
                chatType = chatType,
                msgId = historyCursorMsgId,
                size = HISTORY_SCAN_PAGE_SIZE
            )
            historyPagesScanned++
            var stopScanning = false
            listResult.fold(
                onSuccess = { messages ->
                    if (messages.isEmpty()) {
                        historyReachedEnd = true
                        stopScanning = true
                    } else {
                        ingestMessages(messages)
                        val oldest = messages.minWithOrNull(
                            compareBy<MessageItem> {
                                if (it.msgSeq > 0L) it.msgSeq else Long.MAX_VALUE
                            }.thenBy {
                                ChatSearchMatcher.normalizeTimestampMs(it.timestamp)
                            }
                        ) ?: messages.last()

                        if (oldest.msgId.isBlank() || oldest.msgId == historyCursorMsgId) {
                            historyReachedEnd = true
                            stopScanning = true
                        } else {
                            historyCursorMsgId = oldest.msgId
                            if (messages.size < HISTORY_SCAN_PAGE_SIZE / 2) {
                                // Some pages return smaller batches near conversation creation
                                if (messages.size <= 1) {
                                    historyReachedEnd = true
                                    stopScanning = true
                                }
                            }
                            val oldestMs = ChatSearchMatcher.normalizeTimestampMs(oldest.timestamp)
                            if (startBoundMs != null && oldestMs in 1 until startBoundMs) {
                                stopScanning = true
                            }
                        }
                        publishFilteredResults(keepLoading = true)
                    }
                },
                onFailure = { err ->
                    lastError = err
                    stopScanning = true
                }
            )
            if (stopScanning) break
        }

        val finalState = _uiState.value
        val finalMatches = filterAndSortPool(finalState)
        val moreAvailable = !historyReachedEnd || (keyword.isNotEmpty() && !serverSearchExhausted)

        _uiState.update {
            it.copy(
                isLoading = false,
                isLoadingMore = false,
                isScanningHistory = false,
                results = finalMatches,
                scannedMessageCount = messagePool.size,
                hasMore = moreAvailable,
                error = if (finalMatches.isEmpty() && !isLoadMore) lastError?.message else null
            )
        }
    }

    private fun ingestMessages(messages: List<MessageItem>) {
        var addedNewSenders = false
        for (msg in messages) {
            if (msg.msgId.isBlank()) continue
            val existing = messagePool[msg.msgId]
            messagePool[msg.msgId] = if (existing == null) {
                msg
            } else {
                mergeSearchMessage(existing, msg)
            }
            if (msg.senderId.isNotBlank()) {
                val prev = senderMap[msg.senderId]
                if (prev == null || (prev.avatarUrl.isBlank() && msg.senderAvatar.isNotBlank()) ||
                    (prev.name == prev.userId && msg.senderName.isNotBlank())
                ) {
                    senderMap[msg.senderId] = SearchSenderOption(
                        userId = msg.senderId,
                        name = msg.senderName.ifBlank { prev?.name ?: msg.senderId },
                        avatarUrl = msg.senderAvatar.ifBlank { prev?.avatarUrl.orEmpty() },
                        roleLabel = prev?.roleLabel
                    )
                    addedNewSenders = true
                }
            }
        }
        if (addedNewSenders) {
            publishSenders()
        }
    }

    private fun mergeSearchMessage(existing: MessageItem, incoming: MessageItem): MessageItem {
        // Prefer full protobuf/cached MessageItem metadata over partial /v1/search/chat-search fields
        val base = if (incoming.imageUrl != null || incoming.videoUrl != null || incoming.fileUrl != null || incoming.content.length > existing.content.length) {
            incoming
        } else {
            existing
        }
        val other = if (base === incoming) existing else incoming
        return base.copy(
            senderId = base.senderId.ifBlank { other.senderId },
            senderName = base.senderName.takeIf { it.isNotBlank() && it != "未知用户" } ?: other.senderName,
            senderAvatar = base.senderAvatar.ifBlank { other.senderAvatar },
            msgSeq = if (base.msgSeq > 0L) base.msgSeq else other.msgSeq,
            timestamp = if (base.timestamp > 0L) base.timestamp else other.timestamp,
            imageUrl = base.imageUrl ?: other.imageUrl,
            videoUrl = base.videoUrl ?: other.videoUrl,
            fileUrl = base.fileUrl ?: other.fileUrl,
            fileName = base.fileName ?: other.fileName,
            fileSize = base.fileSize ?: other.fileSize,
            postTitle = base.postTitle ?: other.postTitle,
            postContent = base.postContent ?: other.postContent
        )
    }

    private fun registerSender(option: SearchSenderOption) {
        if (option.userId.isBlank()) return
        val existing = senderMap[option.userId]
        senderMap[option.userId] = if (existing == null) {
            option
        } else {
            existing.copy(
                name = option.name.takeIf { it.isNotBlank() && it != option.userId } ?: existing.name,
                avatarUrl = option.avatarUrl.ifBlank { existing.avatarUrl },
                roleLabel = option.roleLabel ?: existing.roleLabel
            )
        }
    }

    private fun publishSenders() {
        val sorted = senderMap.values.sortedWith(
            compareByDescending<SearchSenderOption> { it.roleLabel == "我" }
                .thenByDescending { it.roleLabel == "群主" }
                .thenByDescending { it.roleLabel == "管理员" }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
        _uiState.update { it.copy(availableSenders = sorted) }
    }

    private fun publishFilteredResults(keepLoading: Boolean) {
        val state = _uiState.value
        val matches = filterAndSortPool(state)
        _uiState.update {
            it.copy(
                results = matches,
                isLoading = if (matches.isNotEmpty()) false else keepLoading && it.isLoading,
                scannedMessageCount = messagePool.size
            )
        }
    }

    private fun filterAndSortPool(state: ChatSearchUiState): List<MessageItem> {
        val (startMs, endMs) = resolveTimeBounds(state)
        val selectedSenderIds = state.selectedSenders
            .mapNotNull { it.userId.takeIf(String::isNotBlank) }
            .toHashSet()
        val keyword = state.keyword.trim()

        return messagePool.values
            .asSequence()
            .filter { msg ->
                !msg.isRecalled && msg.contentType != MessageItem.CONTENT_TYPE_TIP
            }
            .filter { msg ->
                selectedSenderIds.isEmpty() || msg.senderId in selectedSenderIds
            }
            .filter { msg ->
                if (startMs == null && endMs == null) {
                    true
                } else {
                    val ts = ChatSearchMatcher.normalizeTimestampMs(msg.timestamp)
                    (startMs == null || ts >= startMs) && (endMs == null || ts <= endMs)
                }
            }
            .filter { msg ->
                ChatSearchMatcher.matchesCategory(msg, state.category)
            }
            .filter { msg ->
                ChatSearchMatcher.matchesKeyword(msg, keyword)
            }
            .sortedWith(
                compareByDescending<MessageItem> {
                    ChatSearchMatcher.normalizeTimestampMs(it.timestamp)
                }.thenByDescending { it.msgSeq }
            )
            .toList()
    }

    private fun resolveTimeBounds(state: ChatSearchUiState): Pair<Long?, Long?> {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        return when (state.timePreset) {
            SearchTimePreset.ANY -> null to null
            SearchTimePreset.TODAY -> {
                cal.timeInMillis = now
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to now + 86_400_000L
            }
            SearchTimePreset.LAST_7_DAYS -> (now - 7L * 86_400_000L) to (now + 86_400_000L)
            SearchTimePreset.LAST_30_DAYS -> (now - 30L * 86_400_000L) to (now + 86_400_000L)
            SearchTimePreset.LAST_180_DAYS -> (now - 180L * 86_400_000L) to (now + 86_400_000L)
            SearchTimePreset.CUSTOM -> state.customStartMillis to state.customEndMillis
        }
    }

    private fun normalizeUtcPickerRangeToLocalBounds(
        startUtcMillis: Long?,
        endUtcMillis: Long?
    ): Pair<Long?, Long?> {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val localCal = Calendar.getInstance()

        val localStart = startUtcMillis?.let { utc ->
            utcCal.timeInMillis = utc
            localCal.set(
                utcCal.get(Calendar.YEAR),
                utcCal.get(Calendar.MONTH),
                utcCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
            )
            localCal.set(Calendar.MILLISECOND, 0)
            localCal.timeInMillis
        }

        val effectiveEndUtc = endUtcMillis ?: startUtcMillis
        val localEnd = effectiveEndUtc?.let { utc ->
            utcCal.timeInMillis = utc
            localCal.set(
                utcCal.get(Calendar.YEAR),
                utcCal.get(Calendar.MONTH),
                utcCal.get(Calendar.DAY_OF_MONTH),
                23,
                59,
                59
            )
            localCal.set(Calendar.MILLISECOND, 999)
            localCal.timeInMillis
        }
        return localStart to localEnd
    }

    private fun roleLabelFor(permissionLevel: Int): String? = when {
        permissionLevel >= 100 -> "群主"
        permissionLevel >= 2 -> "管理员"
        else -> null
    }

    private companion object {
        const val SERVER_PAGE_SIZE = 50
        const val HISTORY_SCAN_PAGE_SIZE = 50
        const val INITIAL_SERVER_PAGES = 3
        const val LOAD_MORE_SERVER_PAGES = 2
        const val INITIAL_HISTORY_SCAN_PAGES = 6
        const val LOAD_MORE_HISTORY_SCAN_PAGES = 5
        const val TARGET_INITIAL_RESULTS = 25
        const val PAGE_INCREMENT_TARGET = 20
    }
}
