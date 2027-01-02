package com.juhao.murexide.ui.chat

import android.net.Uri
import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.bot.bot_info
import com.juhao.murexide.proto.bot.bot_info_send
import com.juhao.murexide.proto.group.info
import com.juhao.murexide.proto.group.info_send
import com.juhao.murexide.repository.ChatBackgroundRepository
import com.juhao.murexide.repository.ExpressionRepository
import com.juhao.murexide.repository.InstructionRepository
import com.juhao.murexide.repository.BoardRepository
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.repository.ForwardReceiveRequest
import com.juhao.murexide.repository.FriendRepository
import com.juhao.murexide.repository.GroupMemberRepository
import com.juhao.murexide.repository.GroupRepository
import com.juhao.murexide.utils.FileDownloader.downloadFileWithProgress
import com.juhao.murexide.data.*
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.utils.*
import com.juhao.murexide.utils.splitfile.SplitFileTransfer
import com.juhao.murexide.utils.splitfile.RickkobeSplitProtocol
import com.juhao.murexide.network.WebSocketManager
import com.juhao.murexide.network.RecallActor
import com.juhao.murexide.ui.chat.components.AudioPlaybackManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

@Immutable
internal data class ChatComposerState(
    val text: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
    val mentions: List<MentionToken> = emptyList(),
    val sendType: String = "text"
)

data class AvatarMenuState(
    val target: MessageItem? = null,
    val member: GroupMember? = null,
    val isLoadingMember: Boolean = false
)

data class ChatMemberActionState(
    val gagTarget: GroupMember? = null,
    val showGagDialog: Boolean = false,
    val adminTarget: GroupMember? = null,
    val showAdminConfirm: Boolean = false
)

internal fun ChatUiState.withoutComposerFields(): ChatUiState = copy(
    inputText = "",
    inputSelectionStart = 0,
    inputSelectionEnd = 0,
    mentions = emptyList()
)

internal fun ChatUiState.toComposerState(): ChatComposerState = ChatComposerState(
    text = inputText,
    selectionStart = inputSelectionStart,
    selectionEnd = inputSelectionEnd,
    mentions = mentions,
    sendType = sendType
)

class ChatViewModel(
    val token: String,
    val chatId: String,
    private val chatType: Int,
    private val accountStorage: AccountStorage,
    private val settingsStorage: SettingsStorage,
    private val repository: MessageRepository = MessageRepository(),
    private val backgroundRepository: ChatBackgroundRepository = ChatBackgroundRepository(),
    private val expressionRepository: ExpressionRepository = ExpressionRepository(),
    private val instructionRepository: InstructionRepository = InstructionRepository(),
    private val friendRepository: FriendRepository = FriendRepository(),
    private val groupMemberRepository: GroupMemberRepository = GroupMemberRepository(),
    private val boardRepository: BoardRepository = BoardRepository(),
    private val conversationDetailRepository: ConversationDetailRepository = ConversationDetailRepository(),
    private val wsManager: WebSocketManager = WebSocketManager.getInstance(),
    val currentUserId: String = "",
    private val currentUserName: String = "",
    private val currentUserAvatar: String = ""
) : ViewModel() {

    companion object {
        private const val TAG = "ChatViewModel"
        private const val RECALL_CONFIRMATION_GRACE_MS = 1_500L
        private const val HISTORY_PAGE_SIZE = 20
        const val UNREAD_JUMP_CONFIRM_THRESHOLD = 200
        private const val MAX_VOICE_RECORD_SECONDS = 60
    }

    private var sendJob: Job? = null
    private var sendGeneration = 0L
    private var uploadJob: Job? = null
    private var streamPersistJob: Job? = null
    private var streamFlushJob: Job? = null
    private val pendingStreamContent = mutableMapOf<String, StringBuilder>()
    private val pendingStreamPersistIds = mutableSetOf<String>()
    private var mentionSearchJob: Job? = null
    private var voiceRecorder: com.juhao.murexide.utils.VoiceRecorder? = null
    private var voiceTimerJob: Job? = null
    private var voiceAppContext: Context? = null
    private var voiceStopping = false

    private val msgIdCache = mutableSetOf<String>()
    private val freshMessageIds = mutableSetOf<String>()
    private val repeatingMessageIds = mutableSetOf<String>()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()
    val screenState: StateFlow<ChatUiState> = _uiState
        .map(ChatUiState::withoutComposerFields)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = _uiState.value.withoutComposerFields()
        )
    internal val composerState: StateFlow<ChatComposerState> = _uiState
        .map(ChatUiState::toComposerState)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = _uiState.value.toComposerState()
        )

    private val _toastMessage = MutableSharedFlow<String>()
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _buttonEvent = MutableSharedFlow<ButtonEvent>()
    val buttonEvent: SharedFlow<ButtonEvent> = _buttonEvent.asSharedFlow()

    private val _recallDialog = MutableStateFlow(RecallDialogState())
    val recallDialog: StateFlow<RecallDialogState> = _recallDialog.asStateFlow()
    private val pendingRecallConfirmations = mutableMapOf<String, CompletableDeferred<Unit>>()

    private val _avatarMenuState = MutableStateFlow(AvatarMenuState())
    val avatarMenuState: StateFlow<AvatarMenuState> = _avatarMenuState.asStateFlow()

    private val _memberActionState = MutableStateFlow(ChatMemberActionState())
    val memberActionState: StateFlow<ChatMemberActionState> = _memberActionState.asStateFlow()

    private var avatarMemberJob: Job? = null
    private val groupRepository = GroupRepository()

    private val _stickerPanel = MutableStateFlow(StickerPanelState())
    val stickerPanel: StateFlow<StickerPanelState> = _stickerPanel.asStateFlow()

    private val _instructionForm = MutableStateFlow<InstructionItem?>(null)
    val instructionForm: StateFlow<InstructionItem?> = _instructionForm.asStateFlow()

    private val _downloadingFiles = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadingFiles: StateFlow<Map<String, Float>> = _downloadingFiles.asStateFlow()

    private val downloadCalls = java.util.concurrent.ConcurrentHashMap<String, okhttp3.Call>()
    private val splitDownloadJobs = mutableMapOf<String, Job>()
    private val downloadedFileNames = mutableMapOf<String, String>()
    private val downloadedFileUris = mutableMapOf<String, String>()

    private var historyCursorMessageId: String? = null
    private var cachedHistoryCursor: MessageItem? = null
    private var isUsingCachedHistory = false
    private var historyLoadGeneration = 0L
    private var isLoadingMore = false
    private var isLoadingNewer = false
    private val historyLoadMutex = Mutex()

    private var draftSaveJob: Job? = null
    private var draftRestored = false

    private var conversationTotalUnread: Int = 0
    private var openedUnreadCount: Int = 0
    private var jumpTargetIndex: Int = -1
    private var isJumping: Boolean = false
    private var hasJumpedToUnread: Boolean = false
    private var pendingUnreadJumpAfterLoad: Boolean = false

    private var activeSendToken: String = token

    fun switchSendToken(newToken: String) {
        if (newToken.isBlank()) return
        activeSendToken = newToken
    }

    fun getActiveSendToken(): String = activeSendToken

    private fun isActiveAccount(): Boolean = activeSendToken == token

    private var initialUnreadCountApplied = false

    fun setInitialUnreadCount(count: Int) {
        if (initialUnreadCountApplied) return
        if (count < 0) return
        initialUnreadCountApplied = true
        conversationTotalUnread = count
        openedUnreadCount = count
        recomputeJumpTargetIndex()
        if (count > 0 && _uiState.value.messages.isNotEmpty()) {
            maybeAutoLoadForUnreadJump(historyLoadGeneration)
        }
    }

    private fun applyInitialUnreadCount() {
        if (initialUnreadCountApplied) {
            recomputeJumpTargetIndex()
        } else {
            conversationTotalUnread = 0
            openedUnreadCount = 0
            jumpTargetIndex = -1
        }
    }

    private val conversationKey = ConversationKey(chatId = chatId, chatType = chatType)

    init {
        ActiveConversationRegistry.activate(this, conversationKey)
        setupWebSocket()
        loadMessages()
        refreshSenderRemarks()

        viewModelScope.launch {
            val draft = accountStorage.getDraft(chatId, chatType)
            if (draft.isNotEmpty() && !draftRestored) {
                draftRestored = true
                _uiState.update {
                    it.copy(
                        inputText = draft,
                        inputSelectionStart = draft.length,
                        inputSelectionEnd = draft.length
                    )
                }
            }
        }

        viewModelScope.launch {
            delay(200L.milliseconds)
            when (chatType) {
                1 -> loadUserInfo()
                2 -> loadGroupInfo()
                3 -> loadBotInfo()
            }
        }

        viewModelScope.launch {
            _uiState.first { !it.isLoading }
            delay(200L.milliseconds)
            loadBackground()
            if (chatType == 2 || chatType == 3) {
                loadBoard()
                loadInstructionData()
            }
        }
    }

    fun refreshSenderRemarks() {
        viewModelScope.launch(Dispatchers.IO) {
            val accountId = LocalCache.currentAccountId() ?: return@launch
            val remarks = buildMap {
                LocalCache.getCachedConversations(accountId).forEach { conversation ->
                    if (conversation.chatType == 1 && conversation.chatId != currentUserId) {
                        conversation.remark?.takeIf { it.isNotBlank() }?.let { remark ->
                            put(conversation.chatId, remark)
                            conversation.name.takeIf { it.isNotBlank() }?.let { put(it, remark) }
                        }
                    }
                }
                runCatching {
                    val json = Json { ignoreUnknownKeys = true }
                    LocalCache.getPayload(accountId, LocalCache.KIND_CONTACTS)?.payload?.let { payload ->
                        json.decodeFromString(ListSerializer(ContactGroup.serializer()), payload)
                    }.orEmpty()
                }.getOrNull()?.forEach { group ->
                    group.contacts.forEach { contact ->
                        contact.remark?.takeIf { it.isNotBlank() }?.let { remark ->
                            put(contact.chatId, remark)
                            contact.name.takeIf { it.isNotBlank() }?.let { put(it, remark) }
                        }
                    }
                }
            }
            _uiState.update { it.copy(senderRemarks = remarks) }
        }
    }

    private fun loadBoard() {
        _uiState.update { it.copy(boardPanel = it.boardPanel.copy(isLoading = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            boardRepository.getBoard(token, chatId, chatType).onSuccess { boards ->
                _uiState.update {
                    it.copy(
                        boardPanel = it.boardPanel.copy(
                            boards = boards,
                            isLoaded = true,
                            isLoading = false
                        )
                    )
                }
            }.onFailure { e ->
                Log.e(TAG, "Failed to load board", e)
                _uiState.update {
                    it.copy(boardPanel = it.boardPanel.copy(isLoaded = true, isLoading = false))
                }
            }
        }
    }

    private fun applyBoardUpdate(event: WebSocketManager.WsEvent.BoardUpdate) {
        _uiState.update { state ->
            val existing = state.boardPanel.boards
            val item = BoardItem(
                botId = event.botId,
                botName = event.botName,
                content = event.content,
                contentType = event.contentType,
                lastUpdateTime = event.lastUpdateTime
            )
            val updated = if (existing.any { it.botId == event.botId }) {
                existing.map { if (it.botId == event.botId) item else it }
            } else {
                existing + item
            }.filter { it.content.isNotBlank() }
                .sortedByDescending { it.lastUpdateTime }
            state.copy(boardPanel = state.boardPanel.copy(boards = updated))
        }
    }

    fun toggleBoard() {
        _uiState.update {
            it.copy(boardPanel = it.boardPanel.copy(isExpanded = !it.boardPanel.isExpanded))
        }
    }

    private fun loadBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            backgroundRepository.getBackgroundList(token).onSuccess { list ->
                val url = backgroundRepository.resolveBackground(list, chatId)
                _uiState.update { it.copy(backgroundUrl = url) }
            }.onFailure { e ->
                Log.e(TAG, "Failed to load background", e)
            }
        }
    }

    private fun loadGroupInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val requestProto = info_send(group_id = chatId)
                val requestBody = requestProto.encode().toRequestBody("application/octet-stream".toMediaType())

                val request = Request.Builder()
                    .url("${NetworkClient.BASE_URL}/v1/group/info")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body.bytes()
                        val groupInfo = info.ADAPTER.decode(body)
                        if (groupInfo.status?.code == 1) {
                            val data = groupInfo.data_
                            val memberCount = data?.member
                            val ownerId = data?.owner?.takeIf { it.isNotEmpty() }
                            val adminIds = data?.admin?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
                            val permissionLevel = data?.permisson_level ?: 0
                            val limitedMsgType = parseCommaSeparatedInts(data?.limited_msg_type)
                            _uiState.update {
                                it.copy(
                                    memberCount = memberCount,
                                    ownerId = ownerId,
                                    adminIds = adminIds,
                                    myGroupNickname = data?.my_group_nickname,
                                    permissionLevel = permissionLevel,
                                    isAdmin = permissionLevel >= 2,
                                    isGag = data?.is_gag ?: false,
                                    gagUntilTimestamp = data?.gag_until_timestamp ?: 0L,
                                    limitedMsgType = limitedMsgType
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load group info", e)
            }
        }
    }

    private fun loadBotInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val requestProto = bot_info_send(id = chatId)
                val requestBody = requestProto.encode().toRequestBody("application/octet-stream".toMediaType())

                val request = Request.Builder()
                    .url("${NetworkClient.BASE_URL}/v1/bot/bot-info")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body.bytes()
                        val botInfo = bot_info.ADAPTER.decode(body)
                        if (botInfo.status?.code == 1) {
                            val d = botInfo.data_
                            _uiState.update {
                                it.copy(usageCount = d?.headcount)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load bot info", e)
            }
        }
    }

    private fun loadUserInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            conversationDetailRepository.getDetail(token, chatId, chatType).onSuccess { detail ->
                _uiState.update {
                    it.copy(continuousOnlineDay = detail.continuousOnlineDay)
                }
            }.onFailure { error ->
                Log.e(TAG, "Failed to load user info", error)
            }
        }
    }

    private fun setupWebSocket() {
        viewModelScope.launch {
            wsManager.messageFlow.collect { event ->
                when (event) {
                    is WebSocketManager.WsEvent.NewMessage -> {
                        val state = _uiState.value
                        val match = event.message.chatId == chatId ||
                            (event.message.chatType == 1 && event.message.senderId == chatId)
                        if (match && !state.hasNewer) {
                            addReceivedMessage(event.message)
                        }
                    }
                    is WebSocketManager.WsEvent.EditMessage -> {
                        if (event.message.chatId == chatId) {
                            updateEditedMessage(event.message)
                        }
                    }
                    is WebSocketManager.WsEvent.StreamContent -> {
                        updateStreamMessage(event.msgId, event.content)
                    }
                    is WebSocketManager.WsEvent.MessageDeleted -> {
                        pendingRecallConfirmations[event.msgId]?.complete(Unit)
                        applyRecalledMessage(event.message, event.actor)
                    }
                    is WebSocketManager.WsEvent.BoardUpdate -> {
                        if (event.chatId == chatId) {
                            applyBoardUpdate(event)
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    fun loadMessages() {
        val loadGeneration = ++historyLoadGeneration
        historyCursorMessageId = null
        cachedHistoryCursor = null
        isUsingCachedHistory = false
        msgIdCache.clear()
        _uiState.update {
            it.copy(
                isLoading = true,
                hasMore = false,
                error = null
            )
        }

        viewModelScope.launch {
            applyInitialUnreadCount()

            repository.getMessageList(
                token = token,
                chatId = chatId,
                chatType = chatType
            ).onSuccess { messages ->
                if (loadGeneration != historyLoadGeneration) return@onSuccess
                val loadedMessages = messages.map(::withCurrentUserProfileFallback)
                val snapshot = resolveServerHistorySnapshot(
                    existingMessages = _uiState.value.messages,
                    serverMessages = loadedMessages
                )
                msgIdCache.clear()
                msgIdCache.addAll(snapshot.messages.map { it.msgId })
                historyCursorMessageId = snapshot.nextAnchorMessageId
                cachedHistoryCursor = null
                isUsingCachedHistory = false

                _uiState.update {
                    it.copy(
                        messages = snapshot.messages,
                        isLoading = false,
                        hasMore = snapshot.hasMore,
                        error = null
                    )
                }

                recomputeJumpTargetIndex()
                maybeAutoLoadForUnreadJump(loadGeneration)
            }.onFailure { error ->
                if (loadGeneration != historyLoadGeneration) return@onFailure
                val initialCachedMessages = withContext(Dispatchers.IO) {
                    LocalCache.currentAccountId()?.let { accountId ->
                        LocalCache.observeMessages(accountId, chatId, chatType, HISTORY_PAGE_SIZE).first()
                    }.orEmpty()
                }
                if (loadGeneration != historyLoadGeneration) return@onFailure
                cachedHistoryCursor = initialCachedMessages.lastOrNull()
                isUsingCachedHistory = cachedHistoryCursor != null
                if (initialCachedMessages.isNotEmpty()) {
                    msgIdCache.clear()
                    msgIdCache.addAll(initialCachedMessages.map { it.msgId })
                    _uiState.update {
                        it.copy(
                            messages = initialCachedMessages,
                            isLoading = false,
                            hasMore = isUsingCachedHistory &&
                                initialCachedMessages.size >= HISTORY_PAGE_SIZE,
                            error = null
                        )
                    }
                    recomputeJumpTargetIndex()
                    maybeAutoLoadForUnreadJump(loadGeneration)
                    return@onFailure
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasMore = isUsingCachedHistory &&
                            initialCachedMessages.size >= HISTORY_PAGE_SIZE,
                        error = error.message ?: "加载失败"
                    )
                }
            }
        }
    }

    private fun recomputeJumpTargetIndex() {
        if (openedUnreadCount <= 0) {
            jumpTargetIndex = -1
            return
        }
        val list = _uiState.value.messages
        if (list.isEmpty()) {
            jumpTargetIndex = -1
            return
        }
        val idx = (openedUnreadCount - 1).coerceIn(0, list.size - 1)
        jumpTargetIndex = idx
    }

    private fun maybeAutoLoadForUnreadJump(loadGeneration: Long) {
        if (openedUnreadCount <= 0) return
        if (openedUnreadCount <= UNREAD_JUMP_CONFIRM_THRESHOLD) return

        viewModelScope.launch {
            while (isActive) {
                if (loadGeneration != historyLoadGeneration) return@launch
                val list = _uiState.value.messages
                if (list.isEmpty()) return@launch
                if (openedUnreadCount <= list.size) {
                    recomputeJumpTargetIndex()
                    return@launch
                }
                if (!_uiState.value.hasMore) {
                    recomputeJumpTargetIndex()
                    return@launch
                }
                val beforeSize = list.size
                historyLoadMutex.withLock {
                    if (loadGeneration != historyLoadGeneration) return@launch
                    loadOlderMessagesUntil()
                }
                if (loadGeneration != historyLoadGeneration) return@launch
                val added = _uiState.value.messages.size - beforeSize
                if (added <= 0) {
                    recomputeJumpTargetIndex()
                    return@launch
                }
            }
        }
    }

    fun loadMore() {
        val hasUsableCursor = if (isUsingCachedHistory) {
            cachedHistoryCursor != null
        } else {
            historyCursorMessageId != null
        }
        if (
            isLoadingMore ||
            !_uiState.value.hasMore ||
            !hasUsableCursor ||
            !historyLoadMutex.tryLock()
        ) return

        viewModelScope.launch {
            try {
                loadOlderMessagesUntil()
            } finally {
                historyLoadMutex.unlock()
            }
        }
    }

    fun loadNewer() {
        if (isLoadingNewer) return

        val state = _uiState.value
        if (!state.hasNewer || state.messages.isEmpty()) return
        if (token.isBlank()) return

        viewModelScope.launch {
            if (isLoadingNewer) return@launch

            isLoadingNewer = true
            _uiState.update { it.copy(isLoadingNewer = true) }

            try {
                val currentMessages = _uiState.value.messages
                if (currentMessages.isEmpty()) return@launch

                val newestMessage = currentMessages.maxByOrNull { it.msgSeq } ?: return@launch

                val result = if (newestMessage.msgSeq > 0L) {
                    val seqResult = repository.getMessagesBySeq(
                        token = token,
                        chatId = chatId,
                        chatType = chatType,
                        msgSeq = newestMessage.msgSeq
                    )
                    if (seqResult.isSuccess && seqResult.getOrNull().orEmpty().any { it.msgId !in msgIdCache }) {
                        seqResult
                    } else {
                        repository.getMessagesAroundMsgId(
                            token = token,
                            chatId = chatId,
                            chatType = chatType,
                            msgId = newestMessage.msgId,
                            msgSeq = newestMessage.msgSeq
                        )
                    }
                } else {
                    repository.getMessagesAroundMsgId(
                        token = token,
                        chatId = chatId,
                        chatType = chatType,
                        msgId = newestMessage.msgId,
                        msgSeq = newestMessage.msgSeq
                    )
                }

                result.onSuccess { page ->
                    val current = _uiState.value.messages

                    val fresh = page
                        .map(::withCurrentUserProfileFallback)
                        .filter { it.msgId !in msgIdCache }

                    if (fresh.isEmpty()) {
                        _uiState.update { it.copy(hasNewer = false) }
                        return@onSuccess
                    }

                    msgIdCache.addAll(fresh.map { it.msgId })

                    val merged = (current + fresh)
                        .distinctBy { it.msgId }
                        .sortedByDescending { it.timestamp }

                    _uiState.update {
                        it.copy(
                            messages = merged,
                            hasNewer = fresh.size >= HISTORY_PAGE_SIZE
                        )
                    }
                }
            } finally {
                isLoadingNewer = false
                _uiState.update { it.copy(isLoadingNewer = false) }
            }
        }
    }

    override fun onCleared() {
        _downloadingFiles.value = emptyMap()
        downloadCalls.values.forEach { it.cancel() }
        downloadCalls.clear()
        splitDownloadJobs.values.forEach { it.cancel() }
        draftSaveJob?.cancel()
        mentionSearchJob?.cancel()
        voiceTimerJob?.cancel()
        voiceRecorder?.release()
        voiceRecorder = null
        val text = _uiState.value.inputText
        val sending = _uiState.value.isSending
        accountStorage.saveDraftInBackground(
            chatId = chatId,
            chatType = chatType,
            draft = if (!sending && text.isNotBlank()) text else ""
        )
        ActiveConversationRegistry.deactivate(this)
        super.onCleared()
    }

    suspend fun loadQuotedMessage(messageId: String, messageSeq: Long? = null): Boolean {
        if (messageId.isBlank()) return false
        if (_uiState.value.messages.any { it.msgId == messageId }) return true

        _uiState.update { it.copy(locatingMessage = true) }

        return try {
            historyLoadMutex.withLock {
                if (_uiState.value.messages.any { it.msgId == messageId }) return@withLock true
                if (token.isBlank()) return@withLock false
                loadQuotedMessageByChain(messageId, messageSeq)
            }
        } finally {
            _uiState.update {
                if (it.messages.none { m -> m.msgId == messageId }) {
                    _toastMessage.emit("未找到目标消息")
                }
                it.copy(locatingMessage = false)
            }
        }
    }

    private suspend fun loadQuotedMessageByChain(targetMessageId: String, targetMessageSeq: Long?): Boolean {
        val current = _uiState.value.messages
        val minExistingSendTime = current.minOfOrNull { it.timestamp }
        val timeGapThresholdMs = 4 * 60 * 60 * 1000L
        val maxChainIterations = 10

        val accumulated = mutableListOf<MessageItem>()
        val fetchedIds = mutableSetOf<String>()

        var nextMsgId: String? = targetMessageId
        var nextMsgSeq: Long = targetMessageSeq ?: -1L
        var iteration = 0

        while (nextMsgId != null && iteration < maxChainIterations) {
            iteration++

            val page = repository.getMessagesAroundMsgId(
                token = token,
                chatId = chatId,
                chatType = chatType,
                msgId = nextMsgId,
                msgSeq = nextMsgSeq,
                msgCount = 30
            ).getOrElse { emptyList() }

            if (page.isEmpty()) break

            val fresh = page.filter { it.msgId !in fetchedIds }
            if (fresh.isEmpty()) break

            fresh.forEach {
                fetchedIds.add(it.msgId)
                accumulated.add(it)
            }

            val newest = accumulated.maxByOrNull { it.timestamp }
            if (minExistingSendTime == null || newest == null) break

            val timeDiff = minExistingSendTime - newest.timestamp
            if (timeDiff <= timeGapThresholdMs) break

            if (newest.msgId == nextMsgId) break

            nextMsgId = newest.msgId
            nextMsgSeq = newest.msgSeq.takeIf { it > 0L } ?: -1L
        }

        if (accumulated.isEmpty()) return false

        historyLoadGeneration++

        val combined = accumulated
            .distinctBy { it.msgId }
            .sortedByDescending { it.timestamp }

        msgIdCache.clear()
        msgIdCache.addAll(combined.map { it.msgId })

        val oldest = combined.minByOrNull { it.timestamp }
        historyCursorMessageId = oldest?.msgId
        cachedHistoryCursor = null
        isUsingCachedHistory = false

        _uiState.update {
            it.copy(
                messages = combined,
                hasMore = oldest != null,
                hasNewer = true,
                isLoading = false,
                error = null
            )
        }

        return _uiState.value.messages.any { it.msgId == targetMessageId }
    }

    private suspend fun loadOlderMessagesUntil(targetMessageId: String? = null): Boolean {
        if (targetMessageId != null && _uiState.value.messages.any { it.msgId == targetMessageId }) {
            return true
        }
        if (!_uiState.value.hasMore) {
            if (targetMessageId != null) {
                _toastMessage.emit("原消息已删除或不可查看")
            }
            return false
        }

        isLoadingMore = true
        _uiState.update { it.copy(isLoadingMore = true) }
        val loadGeneration = historyLoadGeneration

        try {
            if (isUsingCachedHistory) {
                return loadOlderCachedMessagesUntil(
                    targetMessageId = targetMessageId,
                    loadGeneration = loadGeneration
                )
            }

            while (true) {
                if (loadGeneration != historyLoadGeneration) return false
                val anchorMessageId = historyCursorMessageId
                    ?: return quotedMessageUnavailable(targetMessageId)

                val result = repository.getMessageList(
                    token = token,
                    chatId = chatId,
                    chatType = chatType,
                    msgId = anchorMessageId,
                    size = 50
                )
                if (loadGeneration != historyLoadGeneration) return false
                val error = result.exceptionOrNull()
                if (error != null) {
                    cachedHistoryCursor = _uiState.value.messages.lastOrNull()
                    isUsingCachedHistory = cachedHistoryCursor != null &&
                        LocalCache.currentAccountId() != null
                    if (isUsingCachedHistory) {
                        return loadOlderCachedMessagesUntil(
                            targetMessageId = targetMessageId,
                            loadGeneration = loadGeneration
                        )
                    }
                    if (targetMessageId != null) {
                        _toastMessage.emit("加载原消息失败")
                    }
                    return false
                }

                val resolvedMessages = result.getOrThrow().map(::withCurrentUserProfileFallback)
                if (resolvedMessages.isEmpty()) {
                    _uiState.update { it.copy(hasMore = false) }
                    return quotedMessageUnavailable(targetMessageId)
                }

                val page = resolveOlderMessagePage(
                    knownMessageIds = msgIdCache,
                    currentAnchorMessageId = anchorMessageId,
                    messages = resolvedMessages
                )
                val newMessages = page.newMessages
                if (newMessages.isNotEmpty()) {
                    msgIdCache.addAll(newMessages.map { it.msgId })
                    _uiState.update {
                        it.copy(messages = it.messages + newMessages, hasMore = true)
                    }
                }
                historyCursorMessageId = page.nextAnchorMessageId

                if (targetMessageId != null &&
                    _uiState.value.messages.any { it.msgId == targetMessageId }
                ) {
                    return true
                }

                if (!page.madeCursorProgress) {
                    _uiState.update { it.copy(hasMore = false) }
                    return quotedMessageUnavailable(targetMessageId)
                }

                if (targetMessageId == null) return true
            }
        } finally {
            isLoadingMore = false
            _uiState.update { it.copy(isLoadingMore = false) }
        }
    }

    private suspend fun loadOlderCachedMessagesUntil(
        targetMessageId: String?,
        loadGeneration: Long
    ): Boolean {
        val accountId = LocalCache.currentAccountId()
            ?: return quotedMessageUnavailable(targetMessageId)

        while (true) {
            if (loadGeneration != historyLoadGeneration || !isUsingCachedHistory) return false
            val anchorMessage = cachedHistoryCursor
                ?: return quotedMessageUnavailable(targetMessageId)
            val cachedMessages = LocalCache.getCachedMessagesBefore(
                accountId = accountId,
                chatId = chatId,
                chatType = chatType,
                beforeTimestamp = anchorMessage.timestamp,
                beforeMsgSeq = anchorMessage.msgSeq,
                beforeMsgId = anchorMessage.msgId,
                limit = HISTORY_PAGE_SIZE
            )
            if (loadGeneration != historyLoadGeneration || !isUsingCachedHistory) return false
            if (cachedMessages.isEmpty()) {
                cachedHistoryCursor = null
                _uiState.update { it.copy(hasMore = false) }
                return quotedMessageUnavailable(targetMessageId)
            }

            val page = resolveCachedHistoryPage(
                knownMessageIds = msgIdCache,
                currentAnchorMessageId = anchorMessage.msgId,
                messages = cachedMessages,
                pageSize = HISTORY_PAGE_SIZE
            )
            cachedHistoryCursor = page.nextAnchorMessage
            if (page.newMessages.isNotEmpty()) {
                msgIdCache.addAll(page.newMessages.map { it.msgId })
            }
            _uiState.update {
                it.copy(
                    messages = it.messages + page.newMessages,
                    hasMore = page.hasMore
                )
            }

            if (targetMessageId != null &&
                _uiState.value.messages.any { it.msgId == targetMessageId }
            ) {
                return true
            }
            if (!page.madeCursorProgress || !page.hasMore) {
                return quotedMessageUnavailable(targetMessageId)
            }
            if (targetMessageId == null) return true
        }
    }

    private suspend fun quotedMessageUnavailable(targetMessageId: String?): Boolean {
        if (targetMessageId != null) {
            _toastMessage.emit("原消息已删除或不可查看")
        }
        return false
    }

    fun refresh() {
        val anchorUpdateTs = _uiState.value.messages
            .minOfOrNull { it.updateTimestamp.takeIf { ts -> ts > 0L } ?: it.timestamp }
        _uiState.update { it.copy(hasNewer = false) }
        loadMessages()
        if (anchorUpdateTs != null && anchorUpdateTs > 0L && token.isNotBlank()) {
            syncUpdatedMessages(anchorUpdateTs)
        }
    }

    private fun syncUpdatedMessages(sinceTimestamp: Long) {
        viewModelScope.launch {
            repository.getMessagesByUpdate(
                token = token,
                chatId = chatId,
                chatType = chatType,
                updateTime = sinceTimestamp
            ).onSuccess { updatedList ->
                updatedList.forEach { updated ->
                    if (updated.isRecalled) {
                        applyRecalledMessage(updated)
                    } else if (updated.isEdited) {
                        updateEditedMessage(updated)
                    }
                }
            }
        }
    }

    fun updateInputText(
        text: String,
        mentions: List<MentionToken>,
        selectionStart: Int,
        selectionEnd: Int
    ) {
        val state = _uiState.value
        val safeStart = selectionStart.coerceIn(0, text.length)
        val safeEnd = selectionEnd.coerceIn(0, text.length)
        if (
            state.inputText == text &&
            state.mentions == mentions &&
            state.inputSelectionStart == safeStart &&
            state.inputSelectionEnd == safeEnd
        ) return
        _uiState.update {
            it.copy(
                inputText = text,
                mentions = mentions,
                inputSelectionStart = safeStart,
                inputSelectionEnd = safeEnd
            )
        }

        draftSaveJob?.cancel()
        draftSaveJob = viewModelScope.launch {
            delay(500L.milliseconds)
            val current = _uiState.value.inputText
            if (current.isNotBlank() && !_uiState.value.isSending) {
                accountStorage.saveDraft(chatId, chatType, current)
            } else if (current.isBlank()) {
                accountStorage.clearDraft(chatId, chatType)
            }
        }
    }

    fun setReplyTo(message: MessageItem) {
        _uiState.update { it.copy(replyTo = message) }
    }

    fun clearReplyTo() {
        _uiState.update { it.copy(replyTo = null) }
    }

    private fun launchSend(errorPrefix: String = "", block: suspend () -> Unit) {
        if (_uiState.value.isSending) return
        val generation = ++sendGeneration
        _uiState.update { it.copy(isSending = true) }
        sendJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                _toastMessage.emit(errorPrefix + (error.message ?: "发送失败"))
            } finally {
                if (sendGeneration == generation) {
                    sendJob = null
                    _uiState.update { it.copy(isSending = false) }
                }
            }
        }
        sendJob?.start()
    }

    fun cancelSend() {
        val job = sendJob ?: return
        sendGeneration++
        sendJob = null
        job.cancel()
        _uiState.update { it.copy(isSending = false) }
    }

    fun setSendType(type: String) {
        val normalized = when (type) {
            "markdown", "html", "a2ui" -> type
            else -> "text"
        }
        val state = _uiState.value
        val contentType = when (normalized) {
            "markdown" -> MessageItem.CONTENT_TYPE_MARKDOWN
            "html" -> MessageItem.CONTENT_TYPE_HTML
            "a2ui" -> MessageItem.CONTENT_TYPE_A2UI
            else -> MessageItem.CONTENT_TYPE_TEXT
        }
        if (chatType == 2 && !state.isAdmin && contentType in state.limitedMsgType) {
            viewModelScope.launch {
                _toastMessage.emit("当前群聊不允许发送此消息类型")
            }
            return
        }
        _uiState.update { it.copy(sendType = normalized) }
    }

    fun sendMessage(sendTypeOverride: String? = null) {
        val state = _uiState.value
        if (state.editingMessage != null) {
            editCurrentMessage(sendTypeOverride)
            return
        }
        if (state.inputText.isEmpty() || state.isSending) return
        val sendToken = activeSendToken

        launchSend {
            val contentType = when (sendTypeOverride ?: state.sendType) {
                "markdown" -> MessageItem.CONTENT_TYPE_MARKDOWN
                "html" -> MessageItem.CONTENT_TYPE_HTML
                "a2ui" -> MessageItem.CONTENT_TYPE_A2UI
                else -> MessageItem.CONTENT_TYPE_TEXT
            }
            if (chatType == 2 && !state.isAdmin && contentType in state.limitedMsgType) {
                _toastMessage.emit("当前群聊不允许发送此消息类型")
                return@launchSend
            }
            if (contentType == MessageItem.CONTENT_TYPE_A2UI) {
                val a2uiCheck = runCatching { parseA2uiMessages(state.inputText) }
                if (a2uiCheck.isFailure) {
                    _toastMessage.emit(
                        "A2UI 格式校验未通过: ${a2uiCheck.exceptionOrNull()?.message ?: "无效的 A2UI JSON"}"
                    )
                    return@launchSend
                }
            }
            val mentionedIds = MentionUtils.mentionedUserIds(state.inputText, state.mentions)

            val content = MessageContent(
                text = state.inputText,
                mentionedId = mentionedIds,
                quoteMsgText = state.replyTo?.getQuoteText(),
                quoteImageUrl = state.replyTo?.imageUrl,
                quoteImageName = state.replyTo?.imageUrl?.toUri()?.lastPathSegment
            )

            val msgId = repository.sendMessage(
                token = sendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = contentType,
                quoteMsgId = state.replyTo?.msgId,
                commandId = state.pendingCommandId
            ).getOrThrow()
            currentCoroutineContext().ensureActive()
            draftSaveJob?.cancel()
            draftSaveJob = null
            accountStorage.clearDraft(chatId, chatType)
            currentCoroutineContext().ensureActive()
            if (sendToken == token) {
                addSentMessage(
                    msgId = msgId,
                    content = content,
                    contentType = contentType,
                    quoteMsgId = state.replyTo?.msgId,
                    commandId = state.pendingCommandId,
                    commandName = state.pendingCommandName
                )
            }
            _uiState.update {
                it.copy(
                    inputText = "",
                    inputSelectionStart = 0,
                    inputSelectionEnd = 0,
                    replyTo = null,
                    mentions = emptyList(),
                    pendingCommandId = null,
                    pendingCommandName = null,
                    pendingCommandHint = null
                )
            }
        }
    }

    fun repeatMessage(message: MessageItem) {
        if (message.msgId.isBlank() || message.isRecalled ||
            message.contentType == MessageItem.CONTENT_TYPE_TIP
        ) return
        if (!repeatingMessageIds.add(message.msgId)) return
        val sendToken = activeSendToken

        viewModelScope.launch {
            try {
                repository.forwardMessage(
                    token = sendToken,
                    msgId = message.msgId,
                    sourceChatType = chatType,
                    recipients = listOf(ForwardReceiveRequest(chatId = chatId, chatType = chatType))
                ).onSuccess {
                    refresh()
                }.onFailure { error ->
                    _toastMessage.emit("+1 失败: ${error.message ?: "转发失败"}")
                }
            } finally {
                repeatingMessageIds.remove(message.msgId)
            }
        }
    }

    fun uploadAndSendMedia(uris: List<Uri>, context: Context) {
        if (uris.isEmpty()) return
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            var successCount = 0
            var failCount = 0
            uris.forEach { uri ->
                val isVideo = context.contentResolver.getType(uri)?.startsWith("video/") == true
                if (uploadSingleMedia(uri, context, isVideo)) successCount++ else failCount++
            }
            if (failCount > 0) {
                _toastMessage.emit(
                    if (uris.size > 1) "已发送 $successCount 项，$failCount 项失败" else "发送失败"
                )
            }
        }
    }

    private suspend fun uploadSingleMedia(
        uri: Uri,
        context: Context,
        isVideo: Boolean
    ): Boolean {
        _uiState.update {
            it.copy(
                isUploading = true,
                uploadProgress = 0f,
                uploadImagePath = uri.toString()
            )
        }

        return try {
            val uploader = QiniuUploader(
                context = context,
                userToken = token,
                uploadType = if (isVideo) 2 else 1
            )

            val result = uploader.uploadFromUri(
                context = context,
                uri = uri,
                onProgress = { progress ->
                    _uiState.update { it.copy(uploadProgress = progress) }
                }
            )

            if (!currentCoroutineContext().isActive) {
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                }
                return false
            }

            result.onSuccess { response ->
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 1f, uploadImagePath = null)
                }
                if (isVideo) sendVideoMessage(response) else sendImageMessage(response)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                }
                val prefix = if (isVideo) "视频" else "图片"
                _toastMessage.emit("${prefix}上传失败: ${error.message}")
            }

            result.isSuccess
        } catch (e: CancellationException) {
            _uiState.update {
                it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
            }
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
            }
            _toastMessage.emit("上传失败: ${e.message}")
            false
        }
    }

    private fun sendVideoMessage(upload: QiniuUploadResponse) {
        val state = _uiState.value

        viewModelScope.launch {
            val content = MessageContent(
                video = upload.key,
                text = "",
                quoteMsgText = state.replyTo?.getQuoteText(),
                quoteImageUrl = state.replyTo?.imageUrl,
                quoteImageName = state.replyTo?.imageUrl?.toUri()?.lastPathSegment,
                media = upload.toMessageMedia()
            )

            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_VIDEO,
                quoteMsgId = state.replyTo?.msgId
            ).onSuccess { msgId ->
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_VIDEO,
                        quoteMsgId = state.replyTo?.msgId
                    )
                }
                _uiState.update { it.copy(replyTo = null) }
            }.onFailure { error ->
                _toastMessage.emit("发送失败: ${error.message}")
            }
        }
    }

    fun cancelUpload() {
        uploadJob?.cancel()
        _uiState.update {
            it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
        }
    }

    private fun sendImageMessage(upload: QiniuUploadResponse) {
        val state = _uiState.value

        viewModelScope.launch {
            val content = MessageContent(
                image = upload.key,
                text = "",
                quoteMsgText = state.replyTo?.getQuoteText(),
                quoteImageUrl = state.replyTo?.imageUrl,
                quoteImageName = state.replyTo?.imageUrl?.toUri()?.lastPathSegment,
                media = upload.toMessageMedia()
            )

            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_IMAGE,
                quoteMsgId = state.replyTo?.msgId
            ).onSuccess { msgId ->
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_IMAGE,
                        quoteMsgId = state.replyTo?.msgId
                    )
                }
                _uiState.update { it.copy(replyTo = null) }
            }.onFailure { error ->
                _toastMessage.emit("发送失败: ${error.message}")
            }
        }
    }

    // ===================== 语音消息 =====================

    /** 开始录音（调用前需已取得 RECORD_AUDIO 权限）。 */
    fun startVoiceRecording(context: Context) {
        val state = _uiState.value
        if (state.isRecordingVoice || state.isUploading || state.isSending || voiceStopping) return
        voiceAppContext = context.applicationContext
        // 录音时停止正在播放的语音，避免串音
        AudioPlaybackManager.stop()
        viewModelScope.launch {
            val recorder = VoiceRecorder(context.applicationContext)
            val started = withContext(Dispatchers.IO) { recorder.start() }
            if (!started) {
                recorder.release()
                _toastMessage.emit("录音启动失败，请检查麦克风权限")
                return@launch
            }
            voiceRecorder?.release()
            voiceRecorder = recorder
            _uiState.update {
                it.copy(isRecordingVoice = true, voiceRecordingSeconds = 0)
            }
            voiceTimerJob?.cancel()
            voiceTimerJob = viewModelScope.launch {
                while (_uiState.value.isRecordingVoice) {
                    delay(200L)
                    val seconds = recorder.elapsedSeconds()
                    _uiState.update { it.copy(voiceRecordingSeconds = seconds) }
                    if (seconds >= MAX_VOICE_RECORD_SECONDS) {
                        _toastMessage.emit("已达最长录音时长（${MAX_VOICE_RECORD_SECONDS}秒），自动发送")
                        stopVoiceRecording()
                        return@launch
                    }
                }
            }
        }
    }

    /** 停止录音并作为语音消息发送。 */
    fun stopVoiceRecording() {
        if (voiceStopping) return
        val recorder = voiceRecorder ?: return
        val appContext = voiceAppContext ?: return
        voiceStopping = true
        voiceRecorder = null
        voiceTimerJob?.cancel()
        uploadJob?.cancel()
        _uiState.update {
            it.copy(
                isRecordingVoice = false,
                voiceRecordingSeconds = 0,
                isUploading = true,
                uploadProgress = 0f,
                uploadImagePath = null
            )
        }
        uploadJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { recorder.stop() }
                if (result == null) {
                    _uiState.update {
                        it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                    }
                    _toastMessage.emit("录音失败，请重试")
                    return@launch
                }
                val (file, seconds) = result
                _uiState.update { it.copy(uploadImagePath = file.absolutePath) }
                val uploader = QiniuUploader(
                    context = appContext,
                    userToken = activeSendToken,
                    uploadType = 4
                )
                val uploadResult = uploader.upload(
                    input = file.absolutePath,
                    onProgress = { progress ->
                        _uiState.update { it.copy(uploadProgress = progress) }
                    }
                )
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                }
                uploadResult.onSuccess { response ->
                    sendAudioMessage(response, seconds)
                }.onFailure { error ->
                    _toastMessage.emit("语音上传失败: ${error.message}")
                }
            } finally {
                recorder.release()
                voiceStopping = false
            }
        }
    }

    /** 取消录音并删除录音文件。 */
    fun cancelVoiceRecording() {
        if (voiceStopping) return
        val recorder = voiceRecorder ?: return
        voiceStopping = true
        voiceRecorder = null
        voiceTimerJob?.cancel()
        _uiState.update {
            it.copy(isRecordingVoice = false, voiceRecordingSeconds = 0)
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { recorder.cancel() }
            } finally {
                recorder.release()
                voiceStopping = false
            }
        }
    }

    /** 选择设备内的音频文件，以语音消息模式上传并发送（content_type = 11）。 */
    fun sendFileAsVoice(uri: Uri, context: Context) {
        val state = _uiState.value
        if (state.isUploading || state.isSending) return
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUploading = true,
                    uploadProgress = 0f,
                    uploadImagePath = uri.toString()
                )
            }
            try {
                val uploader = QiniuUploader(
                    context = context,
                    userToken = activeSendToken,
                    uploadType = 4
                )
                val result = uploader.uploadFromUri(
                    context = context,
                    uri = uri,
                    onProgress = { progress ->
                        _uiState.update { it.copy(uploadProgress = progress) }
                    }
                )
                if (!isActive) {
                    _uiState.update {
                        it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                    }
                    return@launch
                }
                result.onSuccess { response ->
                    val seconds = audioDurationSeconds(context, uri)
                    _uiState.update {
                        it.copy(isUploading = false, uploadProgress = 1f, uploadImagePath = null)
                    }
                    sendAudioMessage(response, seconds)
                }.onFailure { error ->
                    _uiState.update {
                        it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                    }
                    _toastMessage.emit("语音文件上传失败: ${error.message}")
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                }
                _toastMessage.emit("已取消上传")
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isUploading = false, uploadProgress = 0f, uploadImagePath = null)
                }
                _toastMessage.emit("语音文件上传失败: ${e.message}")
            }
        }
    }

    /** 读取音频时长（毫秒转秒），失败时兜底 1 秒。 */
    private suspend fun audioDurationSeconds(context: Context, uri: Uri): Int =
        withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val ms = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?: 0L
                    (ms / 1000).toInt().coerceAtLeast(1)
                } finally {
                    runCatching { retriever.release() }.let { }
                }
            }.getOrDefault(1)
        }

    private fun sendAudioMessage(upload: QiniuUploadResponse, audioSeconds: Int) {
        val state = _uiState.value
        viewModelScope.launch {
            val content = MessageContent(
                audio = upload.key,
                audioTime = audioSeconds,
                text = "",
                quoteMsgText = state.replyTo?.getQuoteText(),
                quoteImageUrl = state.replyTo?.imageUrl,
                quoteImageName = state.replyTo?.imageUrl?.toUri()?.lastPathSegment,
                media = upload.toMessageMedia()
            )
            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_AUDIO,
                quoteMsgId = state.replyTo?.msgId
            ).onSuccess { msgId ->
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_AUDIO,
                        quoteMsgId = state.replyTo?.msgId
                    )
                }
                _uiState.update { it.copy(replyTo = null) }
            }.onFailure { error ->
                _toastMessage.emit("发送失败: ${error.message}")
            }
        }
    }

    fun uploadAndSendFile(uri: Uri, context: Context) {
        val previousJob = uploadJob
        previousJob?.cancel()
        val sendToken = activeSendToken
        val reply = _uiState.value.replyTo
        uploadJob = viewModelScope.launch {
            previousJob?.join()
            _uiState.update {
                it.copy(isUploading = true, uploadProgress = 0f, uploadImagePath = uri.toString())
            }
            try {
                SplitFileTransfer.send(
                    context = context,
                    uri = uri,
                    token = sendToken,
                    onProgress = { progress -> _uiState.update { it.copy(uploadProgress = progress) } }
                ) { payload, contentType ->
                    val content = payload.copy(
                        quoteMsgText = reply?.getQuoteText(),
                        quoteImageUrl = reply?.imageUrl,
                        quoteImageName = reply?.imageUrl?.toUri()?.lastPathSegment
                    )
                    val msgId = repository.sendMessage(
                        token = sendToken,
                        chatId = chatId,
                        chatType = chatType,
                        content = content,
                        contentType = contentType,
                        quoteMsgId = reply?.msgId
                    ).getOrThrow()
                    withContext(Dispatchers.Main) {
                        if (sendToken == token) {
                            addSentMessage(msgId = msgId, content = content, contentType = contentType, quoteMsgId = reply?.msgId)
                        }
                    }
                }
                _uiState.update { it.copy(replyTo = null, uploadProgress = 1f) }
            } catch (_: CancellationException) {
                _toastMessage.emit("已取消上传")
            } catch (error: Exception) {
                _toastMessage.emit("文件发送失败: ${error.message}")
            } finally {
                _uiState.update { it.copy(isUploading = false, uploadImagePath = null) }
            }
        }
    }

    fun onButtonClick(message: MessageItem, button: MessageButton) {
        when (button.actionType) {
            MessageButton.ACTION_JUMP -> {
                val url = button.url?.takeIf { it.isNotBlank() }
                if (url != null) {
                    viewModelScope.launch { _buttonEvent.emit(ButtonEvent.OpenUrl(url)) }
                } else {
                    viewModelScope.launch { _toastMessage.emit("按钮缺少跳转链接") }
                }
            }

            MessageButton.ACTION_COPY -> {
                val value = button.value ?: button.text
                viewModelScope.launch { _buttonEvent.emit(ButtonEvent.CopyText(value)) }
            }

            MessageButton.ACTION_REPORT -> {
                reportButtonClick(message, button)
            }

            else -> {
                viewModelScope.launch { _toastMessage.emit("不支持的按钮操作") }
            }
        }
    }

    private fun reportButtonClick(message: MessageItem, button: MessageButton) {
        val senderId = message.senderId
        if (senderId.isBlank()) {
            viewModelScope.launch { _toastMessage.emit("无法获取机器人信息，按钮操作失败") }
            return
        }
        val value = button.value?.takeIf { it.isNotBlank() }
        if (value == null) {
            viewModelScope.launch { _toastMessage.emit("按钮缺少上报值") }
            return
        }
        viewModelScope.launch {
            repository.reportButtonClick(
                token = token,
                msgId = message.msgId,
                chatId = message.chatId.ifBlank { chatId },
                chatType = message.chatType.takeIf { it > 0 } ?: chatType,
                senderId = senderId,
                buttonValue = value
            ).onFailure { error ->
                _toastMessage.emit("按钮操作失败: ${error.message}")
                Log.e(TAG, "button-report failed", error)
            }
        }
    }

    fun showRecallDialog(msgId: String) {
        if (_recallDialog.value.isSubmitting) return
        _recallDialog.value = RecallDialogState(isOpen = true, msgId = msgId, batchMsgIds = listOf(msgId))
    }

    fun requestBatchRecall() {
        if (_recallDialog.value.isSubmitting) return
        val recallable = _uiState.value.selectedMessages
            .filter { !it.isRecalled && (it.isMine || _uiState.value.isAdmin) }
        if (recallable.isEmpty()) {
            viewModelScope.launch { _toastMessage.emit("所选消息不可撤回") }
            return
        }
        val ids = recallable.map { it.msgId }
        _recallDialog.value = RecallDialogState(
            isOpen = true,
            msgId = ids.first(),
            batchMsgIds = ids
        )
    }

    fun hideRecallDialog() {
        if (_recallDialog.value.isSubmitting) return
        _recallDialog.value = RecallDialogState(isOpen = false)
    }

    fun recallMessage() {
        val dialog = _recallDialog.value
        val batchIds = dialog.batchMsgIds.filter { it.isNotBlank() }
        if (batchIds.size > 1) {
            executeBatchRecall(batchIds)
            return
        }
        val msgId = dialog.msgId ?: batchIds.firstOrNull() ?: return
        if (dialog.isSubmitting || msgId in pendingRecallConfirmations) return

        val recalledMessage = _uiState.value.messages.firstOrNull { it.msgId == msgId }
        if (recalledMessage == null || recalledMessage.isRecalled) {
            _recallDialog.value = RecallDialogState()
            return
        }

        val confirmation = CompletableDeferred<Unit>()
        pendingRecallConfirmations[msgId] = confirmation
        _recallDialog.value = dialog.copy(isSubmitting = true)

        viewModelScope.launch {
            val result = repository.recallMessage(
                token = token,
                msgId = msgId,
                chatId = chatId,
                chatType = chatType
            )
            val confirmedByWebSocket = if (result.isFailure) {
                withTimeoutOrNull(RECALL_CONFIRMATION_GRACE_MS.milliseconds) {
                    confirmation.await()
                    true
                } ?: false
            } else {
                false
            }
            if (pendingRecallConfirmations[msgId] === confirmation) {
                pendingRecallConfirmations.remove(msgId)
            }

            if (result.isSuccess) {
                val actor = currentRecallActor()
                applyRecalledMessage(recalledMessage.copy(isRecalled = true), actor)
                wsManager.publishLocalMessageRecalled(recalledMessage, actor)
                if (_uiState.value.selectionMode) exitSelectionMode()
                closeRecallDialog()
                _toastMessage.emit("撤回成功")
            } else if (confirmedByWebSocket) {
                if (_uiState.value.selectionMode) exitSelectionMode()
                closeRecallDialog()
                _toastMessage.emit("撤回成功")
            } else {
                _recallDialog.update { state ->
                    if (state.msgId == msgId) state.copy(isSubmitting = false) else state
                }
                val error = result.exceptionOrNull()
                _toastMessage.emit("撤回失败: ${error?.message ?: "未知错误"}")
                Log.e(TAG, "recall-msg failed: msgId=$msgId", error)
            }
        }
    }

    private fun executeBatchRecall(msgIds: List<String>) {
        if (_recallDialog.value.isSubmitting) return
        val targets = _uiState.value.messages.filter { it.msgId in msgIds && !it.isRecalled }
        if (targets.isEmpty()) {
            closeRecallDialog()
            exitSelectionMode()
            return
        }
        _recallDialog.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val actor = currentRecallActor()
            val batchResult = repository.recallMessagesBatch(
                token = token,
                msgIds = targets.map { it.msgId },
                chatId = chatId,
                chatType = chatType
            )
            if (batchResult.isSuccess) {
                targets.forEach { message ->
                    applyRecalledMessage(message.copy(isRecalled = true), actor)
                    wsManager.publishLocalMessageRecalled(message, actor)
                }
                exitSelectionMode()
                closeRecallDialog()
                _toastMessage.emit("已撤回 ${targets.size} 条消息")
            } else {
                var successCount = 0
                var failCount = 0
                targets.forEach { message ->
                    repository.recallMessage(
                        token = token,
                        msgId = message.msgId,
                        chatId = chatId,
                        chatType = chatType
                    ).onSuccess {
                        successCount++
                        applyRecalledMessage(message.copy(isRecalled = true), actor)
                        wsManager.publishLocalMessageRecalled(message, actor)
                    }.onFailure {
                        failCount++
                    }
                }
                exitSelectionMode()
                closeRecallDialog()
                when {
                    failCount == 0 -> _toastMessage.emit("已撤回 $successCount 条消息")
                    successCount == 0 -> _toastMessage.emit(
                        "批量撤回失败: ${batchResult.exceptionOrNull()?.message ?: "无权限或超时"}"
                    )
                    else -> _toastMessage.emit("成功撤回 $successCount 条，失败 $failCount 条")
                }
            }
        }
    }

    private fun closeRecallDialog() {
        _recallDialog.value = RecallDialogState()
    }

    private fun currentRecallActor(): RecallActor {
        return RecallActor(
            id = currentUserId.ifBlank { wsManager.loggedInUserId.orEmpty() },
            name = currentUserName
        )
    }

    fun startEditMessage(message: MessageItem) {
        hideStickerPanel()
        hideInstructionPanel()
        _uiState.update {
            it.copy(
                editingMessage = message,
                draftText = if (it.draftText.isEmpty()) it.inputText else it.draftText,
                inputText = message.content,
                inputSelectionStart = message.content.length,
                inputSelectionEnd = message.content.length,
                mentions = emptyList(),
                sendType = when (message.contentType) {
                    MessageItem.CONTENT_TYPE_MARKDOWN -> "markdown"
                    MessageItem.CONTENT_TYPE_HTML -> "html"
                    MessageItem.CONTENT_TYPE_A2UI -> "a2ui"
                    else -> "text"
                },
                replyTo = null,
                pendingCommandId = null,
                pendingCommandName = null,
                pendingCommandHint = null
            )
        }
    }

    fun cancelEdit() {
        _uiState.update {
            it.copy(
                editingMessage = null,
                inputText = it.draftText,
                draftText = "",
                inputSelectionStart = 0,
                inputSelectionEnd = 0,
                mentions = emptyList(),
                sendType = "text"
            )
        }
    }

    private fun editCurrentMessage(sendTypeOverride: String? = null) {
        val state = _uiState.value
        val message = state.editingMessage ?: return
        if (state.inputText.isBlank() || state.isSending) return

        launchSend(errorPrefix = "编辑失败: ") {
            val contentType = when (sendTypeOverride ?: state.sendType) {
                "markdown" -> MessageItem.CONTENT_TYPE_MARKDOWN
                "html" -> MessageItem.CONTENT_TYPE_HTML
                "a2ui" -> MessageItem.CONTENT_TYPE_A2UI
                else -> MessageItem.CONTENT_TYPE_TEXT
            }
            if (chatType == 2 && !state.isAdmin && contentType in state.limitedMsgType) {
                _toastMessage.emit("当前群聊不允许发送此消息类型")
                return@launchSend
            }
            if (contentType == MessageItem.CONTENT_TYPE_A2UI) {
                val a2uiCheck = runCatching { parseA2uiMessages(state.inputText) }
                if (a2uiCheck.isFailure) {
                    _toastMessage.emit(
                        "A2UI 格式校验未通过: ${a2uiCheck.exceptionOrNull()?.message ?: "无效的 A2UI JSON"}"
                    )
                    return@launchSend
                }
            }
            val newContent = state.inputText
            val content = MessageContent(text = newContent)

            repository.editMessage(
                token = token,
                msgId = message.msgId,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = contentType
            ).getOrThrow().let { }
            currentCoroutineContext().ensureActive()
            draftSaveJob?.cancel()
            draftSaveJob = null
            accountStorage.clearDraft(chatId, chatType)
            currentCoroutineContext().ensureActive()
            _uiState.update {
                it.copy(
                    editingMessage = null,
                    inputText = it.draftText,
                    draftText = "",
                    inputSelectionStart = 0,
                    inputSelectionEnd = 0,
                    mentions = emptyList(),
                    sendType = "text"
                )
            }
            val editedMessage = message.copy(
                content = newContent,
                contentType = contentType,
                isEdited = true
            )
            updateEditedMessage(editedMessage)
            wsManager.publishLocalMessageEdited(editedMessage)
            _toastMessage.emit("编辑成功")
        }
    }

    fun toggleStickerPanel() {
        val current = _stickerPanel.value
        if (current.isVisible) {
            _stickerPanel.value = current.copy(isVisible = false)
        } else {
            hideInstructionPanel()
            _stickerPanel.value = current.copy(isVisible = true)
            if (!current.isLoaded && !current.isLoading) {
                loadStickerData()
            }
        }
    }

    fun hideStickerPanel() {
        _stickerPanel.update { it.copy(isVisible = false) }
    }

    fun refreshStickerData() {
        loadStickerData()
    }

    private fun loadStickerData() {
        _stickerPanel.update { it.copy(isLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val exprResult = expressionRepository.getExpressionList(token)
            val packResult = expressionRepository.getStickerList(token)

            val expressions = exprResult.getOrElse {
                Log.e(TAG, "Failed to load expressions", it); emptyList()
            }
            val packs = packResult.getOrElse {
                Log.e(TAG, "Failed to load sticker packs", it); emptyList()
            }

            _stickerPanel.update {
                it.copy(
                    isLoading = false,
                    isLoaded = true,
                    expressions = expressions,
                    stickerPacks = packs
                )
            }
        }
    }

    fun sendExpression(expression: ExpressionItem) {
        sendStickerMessage(
            imageUrl = expression.url,
            expressionId = expression.id.toString()
        )
    }

    fun sendStickerItem(item: StickerItem) {
        sendStickerMessage(
            imageUrl = item.url,
            stickerItemId = item.id,
            stickerPackId = item.stickerPackId
        )
    }

    private fun sendStickerMessage(
        imageUrl: String,
        expressionId: String? = null,
        stickerItemId: Long? = null,
        stickerPackId: Long? = null
    ) {
        val state = _uiState.value

        val content = MessageContent(
            image = imageUrl,
            expressionId = expressionId,
            stickerItemId = stickerItemId,
            stickerPackId = stickerPackId,
            quoteMsgText = state.replyTo?.getQuoteText(),
            quoteImageUrl = state.replyTo?.imageUrl,
            quoteImageName = state.replyTo?.imageUrl?.toUri()?.lastPathSegment
        )

        viewModelScope.launch {
            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_STICKER,
                quoteMsgId = state.replyTo?.msgId
            ).onSuccess { msgId ->
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_STICKER,
                        quoteMsgId = state.replyTo?.msgId
                    )
                }
                hideStickerPanel()
                _uiState.update { it.copy(replyTo = null) }
            }.onFailure { error ->
                _toastMessage.emit("表情发送失败: ${error.message}")
                error.printStackTrace()
            }
        }
    }

    fun toggleInstructionPanel() {
        val panel = _uiState.value.instructionPanel
        if (panel.isVisible) {
            hideInstructionPanel()
        } else {
            hideStickerPanel()
            _uiState.update { it.copy(instructionPanel = it.instructionPanel.copy(isVisible = true)) }
            if (!panel.isLoaded && !panel.isLoading) {
                loadInstructionData()
            }
        }
    }

    fun hideInstructionPanel() {
        _uiState.update { it.copy(instructionPanel = it.instructionPanel.copy(isVisible = false)) }
    }

    private fun loadInstructionData() {
        val currentPanel = _uiState.value.instructionPanel
        if (currentPanel.isLoading) return
        _uiState.update { it.copy(instructionPanel = it.instructionPanel.copy(isLoading = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val bots: List<BotItem>
            val instructions: List<InstructionItem>
            val menus: List<BotMenuItem>
            when (chatType) {
                2 -> {
                    val bundle = instructionRepository.getGroupBotBundle(token, chatId).getOrElse {
                        Log.e(TAG, "Failed to load group bots", it)
                        GroupBotBundle()
                    }
                    bots = bundle.bots
                    instructions = bundle.instructions
                    menus = bundle.menus
                }
                3 -> {
                    val list = instructionRepository.getBotInstructions(
                        token, chatId, botName = state.chatName
                    ).getOrElse {
                        Log.e(TAG, "Failed to load bot instructions", it)
                        emptyList()
                    }
                    val botMenus = instructionRepository.getBotMenus(token, chatId).getOrElse {
                        emptyList()
                    }
                    bots = listOf(BotItem(id = chatId, name = state.chatName, avatarUrl = state.chatAvatar))
                    instructions = list
                    menus = botMenus
                }
                else -> {
                    bots = emptyList()
                    instructions = emptyList()
                    menus = emptyList()
                }
            }
            _uiState.update {
                it.copy(
                    instructionPanel = it.instructionPanel.copy(
                        isLoading = false,
                        isLoaded = true,
                        bots = bots,
                        instructions = instructions,
                        menus = menus
                    )
                )
            }
        }
    }

    fun onBotMenuClick(menu: BotMenuItem, selectedOption: String? = null) {
        when (menu.menuType) {
            BotMenuItem.TYPE_TOGGLE -> {
                val nextSelect = if (menu.isToggled) "0" else "1"
                updateMenuSelectLocal(menu.id, nextSelect)
                viewModelScope.launch {
                    instructionRepository.reportBotMenuAction(
                        token = activeSendToken,
                        chatId = chatId,
                        chatType = chatType,
                        menu = menu,
                        value = nextSelect
                    ).onFailure { err ->
                        updateMenuSelectLocal(menu.id, menu.select)
                        _toastMessage.emit("菜单操作失败: ${err.message}")
                    }
                }
            }
            BotMenuItem.TYPE_DROPDOWN -> {
                val chosen = selectedOption ?: return
                val previous = menu.select
                updateMenuSelectLocal(menu.id, chosen)
                viewModelScope.launch {
                    instructionRepository.reportBotMenuAction(
                        token = activeSendToken,
                        chatId = chatId,
                        chatType = chatType,
                        menu = menu,
                        value = chosen
                    ).onFailure { err ->
                        updateMenuSelectLocal(menu.id, previous)
                        _toastMessage.emit("菜单选择失败: ${err.message}")
                    }
                }
            }
            else -> {
                val trimmedContent = menu.content.trim()
                when {
                    menu.menuAction == BotMenuItem.ACTION_JUMP &&
                        (trimmedContent.startsWith("http://") || trimmedContent.startsWith("https://")) -> {
                        viewModelScope.launch { _buttonEvent.emit(ButtonEvent.OpenUrl(trimmedContent)) }
                    }
                    menu.menuAction == BotMenuItem.ACTION_COPY -> {
                        viewModelScope.launch {
                            _buttonEvent.emit(ButtonEvent.CopyText(trimmedContent.ifBlank { menu.name }))
                        }
                    }
                    else -> {
                        viewModelScope.launch {
                            instructionRepository.reportBotMenuAction(
                                token = activeSendToken,
                                chatId = chatId,
                                chatType = chatType,
                                menu = menu,
                                value = trimmedContent.ifBlank { menu.name }
                            ).onFailure { err ->
                                _toastMessage.emit("菜单触发失败: ${err.message}")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun updateMenuSelectLocal(menuId: Long, newSelect: String) {
        _uiState.update { state ->
            val updatedMenus = state.instructionPanel.menus.map { item ->
                if (item.id == menuId) item.copy(select = newSelect) else item
            }
            state.copy(instructionPanel = state.instructionPanel.copy(menus = updatedMenus))
        }
    }

    fun onInstructionClick(item: InstructionItem) {
        when (item.type) {
            2 -> sendInstructionDirect(item)
            5 -> _instructionForm.value = item
            else -> {
                hideInstructionPanel()
                _uiState.update {
                    it.copy(
                        inputText = item.defaultText,
                        inputSelectionStart = item.defaultText.length,
                        inputSelectionEnd = item.defaultText.length,
                        mentions = emptyList(),
                        pendingCommandId = item.id,
                        pendingCommandName = item.name,
                        pendingCommandHint = item.hintText
                    )
                }
                viewModelScope.launch {
                    accountStorage.saveDraft(chatId, chatType, item.defaultText)
                }
            }
        }
    }

    private fun sendInstructionDirect(item: InstructionItem) {
        viewModelScope.launch {
            val content = MessageContent()
            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_TEXT,
                commandId = item.id
            ).onSuccess { msgId ->
                draftSaveJob?.cancel()
                draftSaveJob = null
                accountStorage.clearDraft(chatId, chatType)
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_TEXT,
                        quoteMsgId = null,
                        commandId = item.id,
                        commandName = item.name
                    )
                }
                hideInstructionPanel()
            }.onFailure { error ->
                _toastMessage.emit("指令发送失败: ${error.message}")
            }
        }
    }

    fun submitInstructionForm(item: InstructionItem, formJson: String) {
        viewModelScope.launch {
            val content = MessageContent(form = formJson)
            repository.sendMessage(
                token = activeSendToken,
                chatId = chatId,
                chatType = chatType,
                content = content,
                contentType = MessageItem.CONTENT_TYPE_TEXT,
                commandId = item.id
            ).onSuccess { msgId ->
                draftSaveJob?.cancel()
                draftSaveJob = null
                accountStorage.clearDraft(chatId, chatType)
                if (isActiveAccount()) {
                    addSentMessage(
                        msgId = msgId,
                        content = content,
                        contentType = MessageItem.CONTENT_TYPE_TEXT,
                        quoteMsgId = null,
                        commandId = item.id,
                        commandName = item.name
                    )
                }
                _instructionForm.value = null
                hideInstructionPanel()
            }.onFailure { error ->
                _toastMessage.emit("指令发送失败: ${error.message}")
            }
        }
    }

    fun dismissInstructionForm() {
        _instructionForm.value = null
    }

    fun clearPendingCommand() {
        _uiState.update {
            it.copy(
                pendingCommandId = null,
                pendingCommandName = null,
                pendingCommandHint = null
            )
        }
    }

    fun addReceivedMessage(message: MessageItem) {
        val resolvedMessage = withCurrentUserProfileFallback(message)
        if (resolvedMessage.msgId in msgIdCache) {
            _uiState.update { state ->
                state.copy(messages = upsertNewestMessage(state.messages, resolvedMessage))
            }
            return
        }

        if (resolvedMessage.isRecalled) {
            return
        }

        msgIdCache.add(resolvedMessage.msgId)
        freshMessageIds.add(resolvedMessage.msgId)
        _uiState.update {
            it.copy(messages = upsertNewestMessage(it.messages, resolvedMessage))
        }

        if (!hasJumpedToUnread && openedUnreadCount > 0) {
            conversationTotalUnread += 1
            openedUnreadCount += 1
            recomputeJumpTargetIndex()
        }
    }

    fun consumeFreshMessage(msgId: String): Boolean = freshMessageIds.remove(msgId)

    private fun withCurrentUserProfileFallback(message: MessageItem): MessageItem {
        if (!message.hasReliableSender) return message

        val belongsToCurrentUser = message.isMine ||
            currentUserId.isNotBlank() && message.senderId == currentUserId
        if (!belongsToCurrentUser) return message

        return message.copy(
            senderId = message.senderId.ifBlank {
                currentUserId.ifBlank { wsManager.loggedInUserId.orEmpty() }
            },
            senderName = message.senderName.ifBlank { currentUserName },
            senderAvatar = message.senderAvatar.ifBlank { currentUserAvatar }
        )
    }

    private fun addSentMessage(
        msgId: String,
        content: MessageContent,
        contentType: Int,
        quoteMsgId: String?,
        commandId: Long? = null,
        commandName: String? = null
    ) {
        val state = _uiState.value
        if (msgId in msgIdCache || state.hasNewer) return

        val ownMessage = _uiState.value.messages.firstOrNull { it.isMine }
        val message = createOutgoingMessage(
            msgId = msgId,
            senderId = currentUserId.ifBlank {
                wsManager.loggedInUserId ?: ownMessage?.senderId.orEmpty()
            },
            senderName = currentUserName.ifBlank { ownMessage?.senderName.orEmpty() },
            senderAvatar = currentUserAvatar.ifBlank { ownMessage?.senderAvatar.orEmpty() },
            chatId = chatId,
            chatType = chatType,
            content = content,
            contentType = contentType,
            quoteMsgId = quoteMsgId,
            commandId = commandId,
            commandName = commandName
        )
        addReceivedMessage(message)
        wsManager.publishLocalMessageSent(message)
    }

    fun updateStreamMessage(msgId: String, content: String) {
        if (content.isEmpty()) return
        pendingStreamContent.getOrPut(msgId) { StringBuilder() }.append(content)
        if (streamFlushJob?.isActive == true) return
        streamFlushJob = viewModelScope.launch {
            delay(40.milliseconds)
            flushStreamMessages()
        }
    }

    private fun flushStreamMessages() {
        if (pendingStreamContent.isEmpty()) return
        val pending = pendingStreamContent.entries.associate { it.key to it.value.toString() }
        pendingStreamContent.clear()
        var changedIds: Set<String> = emptySet()
        _uiState.update { state ->
            val positions = HashMap<String, Int>()
            state.messages.forEachIndexed { index, message ->
                if (message.msgId in pending) positions[message.msgId] = index
            }
            if (positions.isEmpty()) {
                changedIds = emptySet()
                return@update state
            }
            val messages = state.messages.toMutableList()
            positions.forEach { (id, index) ->
                val appended = pending[id] ?: return@forEach
                messages[index] = messages[index].copy(content = messages[index].content + appended)
            }
            changedIds = positions.keys
            state.copy(messages = messages)
        }
        if (changedIds.isNotEmpty()) {
            scheduleStreamPersist(changedIds)
        }
    }

    private fun scheduleStreamPersist(msgIds: Collection<String>) {
        pendingStreamPersistIds.addAll(msgIds)
        if (streamPersistJob?.isActive == true) return
        streamPersistJob = viewModelScope.launch {
            delay(500L.milliseconds)
            if (pendingStreamContent.isNotEmpty()) {
                flushStreamMessages()
            }
            val ids = pendingStreamPersistIds.toSet()
            pendingStreamPersistIds.clear()
            if (ids.isEmpty()) return@launch
            val messages = _uiState.value.messages.filter { it.msgId in ids }
            if (messages.isNotEmpty()) {
                LocalCache.currentAccountId()?.let { accountId ->
                    LocalCache.cacheMessages(accountId, messages)
                }
            }
        }
    }

    fun updateEditedMessage(message: MessageItem) {
        _uiState.update {
            it.copy(
                messages = it.messages.map { msg ->
                    if (msg.msgId == message.msgId)
                        msg.copy(
                            content = message.content,
                            contentType = message.contentType,
                            isEdited = true,
                            isRecalled = message.isRecalled,
                            buttons = message.buttons,
                            updateTimestamp = maxOf(msg.updateTimestamp, message.updateTimestamp)
                        )
                    else
                        msg
                }
            )
        }
        val updated = _uiState.value.messages.firstOrNull { it.msgId == message.msgId } ?: return
        viewModelScope.launch {
            LocalCache.currentAccountId()?.let { accountId ->
                LocalCache.cacheMessages(accountId, listOf(updated))
                LocalCache.applyMessageMutationToConversation(accountId, updated, recalled = false)
            }
        }
    }

    private fun applyRecalledMessage(
        recalledMessage: MessageItem,
        actor: RecallActor? = null
    ) {
        _uiState.update {
            it.copy(messages = it.messages.withRecalledMessage(recalledMessage, actor))
        }
        val updated = _uiState.value.messages.firstOrNull { it.msgId == recalledMessage.msgId } ?: return
        viewModelScope.launch {
            LocalCache.currentAccountId()?.let { accountId ->
                LocalCache.cacheMessages(accountId, listOf(updated))
                LocalCache.applyMessageMutationToConversation(accountId, updated, recalled = true)
            }
        }
    }

    fun enterSelectionMode(message: MessageItem) {
        _uiState.update {
            it.copy(selectionMode = true, selectedMessages = setOf(message))
        }
    }

    fun toggleMessageSelection(message: MessageItem) {
        _uiState.update { state ->
            if (!state.selectionMode) return@update state

            val newSelected = if (state.selectedMessages.contains(message)) {
                state.selectedMessages - message
            } else {
                state.selectedMessages + message
            }

            if (newSelected.isEmpty()) {
                state.copy(selectionMode = false, selectedMessages = emptySet())
            } else {
                state.copy(selectedMessages = newSelected)
            }
        }
    }

    fun removeForwardedMessage(msgId: String) {
        if (msgId.isBlank()) return
        _uiState.update { state ->
            if (msgId !in state.selectedMessages.map { it.msgId }) return@update state
            val remaining = state.selectedMessages.filterNot { it.msgId == msgId }.toSet()
            state.copy(
                selectionMode = remaining.isNotEmpty(),
                selectedMessages = remaining
            )
        }
    }

    fun exitSelectionMode() {
        _uiState.update {
            it.copy(selectionMode = false, selectedMessages = emptySet())
        }
    }

    fun recallSelectedMessages() {
        requestBatchRecall()
    }

    fun startDownload(message: MessageItem, context: Context) {
        val splitText = message.contentType == MessageItem.CONTENT_TYPE_TEXT && RickkobeSplitProtocol.parse(message.content) != null
        if (SplitFileTransfer.isManifest(message.fileName) || splitText) {
            startSplitDownload(message, context)
            return
        }
        val fileUrl = message.fileUrl ?: return
        val fileName = message.fileName ?: "file_${System.currentTimeMillis()}"
        if (message.msgId in _downloadingFiles.value) return
        if (downloadCalls.containsKey(message.msgId)) return

        _downloadingFiles.update { it + (message.msgId to 0f) }
        _uiState.update { it.copy(downloadedFiles = it.downloadedFiles - message.msgId) }

        viewModelScope.launch {
            try {
                downloadFileWithProgress(
                    url = fileUrl,
                    fileName = fileName,
                    context = context,
                    onProgress = { progress ->
                        _downloadingFiles.update { it + (message.msgId to progress) }
                    },
                    onComplete = { savedPath ->
                        _downloadingFiles.update { it - message.msgId }
                        downloadedFileUris[message.msgId] = savedPath
                        _uiState.update { it.copy(downloadedFiles = it.downloadedFiles + message.msgId) }
                        viewModelScope.launch { _toastMessage.emit("文件已保存到: $savedPath") }
                    },
                    onError = { error ->
                        if (_downloadingFiles.value.containsKey(message.msgId)) {
                            _downloadingFiles.update { it - message.msgId }
                            _uiState.update { it.copy(downloadedFiles = it.downloadedFiles - message.msgId) }
                            viewModelScope.launch { _toastMessage.emit("下载失败: $error") }
                        }
                    },
                    onCallCreated = { call ->
                        downloadCalls[message.msgId] = call
                    }
                )
            } finally {
                downloadCalls.remove(message.msgId)
            }
        }
    }

    private fun startSplitDownload(message: MessageItem, context: Context) {
        if (message.msgId in _downloadingFiles.value || splitDownloadJobs.containsKey(message.msgId)) return
        _downloadingFiles.update { it + (message.msgId to 0f) }
        _uiState.update { it.copy(downloadedFiles = it.downloadedFiles - message.msgId) }
        val initialMessages = _uiState.value.messages
        splitDownloadJobs[message.msgId] = viewModelScope.launch {
            try {
                val saved = SplitFileTransfer.download(
                    context = context,
                    anchor = message,
                    initialMessages = initialMessages,
                    loadPage = { cursor -> repository.getMessageList(token, chatId, chatType, msgId = cursor, size = 100).getOrThrow() },
                    onProgress = { progress ->
                        _downloadingFiles.update { if (message.msgId in it) it + (message.msgId to progress) else it }
                    },
                    onCallCreated = { call ->
                        downloadCalls[message.msgId] = call
                        if (message.msgId !in _downloadingFiles.value) call.cancel()
                    }
                )
                downloadedFileUris[message.msgId] = saved.path
                downloadedFileNames[message.msgId] = saved.name
                _uiState.update { it.copy(downloadedFiles = it.downloadedFiles + message.msgId) }
                _toastMessage.emit("文件已还原并保存到 Download/Murexide")
                FileDownloader.openFile(context, saved.path, saved.name)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (message.msgId in _downloadingFiles.value) _toastMessage.emit("分块下载失败: ${error.message}")
            } finally {
                _downloadingFiles.update { it - message.msgId }
                downloadCalls.remove(message.msgId)
                splitDownloadJobs.remove(message.msgId)
            }
        }
    }

    fun cancelDownload(msgId: String) {
        splitDownloadJobs[msgId]?.cancel()
        downloadCalls.remove(msgId)?.cancel()
        _downloadingFiles.update { it - msgId }
        _uiState.update { it.copy(downloadedFiles = it.downloadedFiles - msgId) }
        viewModelScope.launch { _toastMessage.emit("已取消下载") }
    }

    fun openDownloadedFile(message: MessageItem, context: Context) {
        val path = downloadedFileUris[message.msgId] ?: return
        FileDownloader.openFile(context, path, downloadedFileNames[message.msgId] ?: message.fileName ?: "file")
    }

    fun updateNickName(value: String) = _uiState.update { it.copy(myGroupNickname = value) }

    fun toggleAvatarMenu(message: MessageItem) {
        if (_avatarMenuState.value.target?.msgId == message.msgId) {
            closeAvatarMenu()
        } else {
            openAvatarMenu(message)
        }
    }

    fun openAvatarMenu(message: MessageItem) {
        val state = _uiState.value
        val cached = state.groupMembers.members.firstOrNull { it.userId == message.senderId }
        val member = cached ?: GroupMember(
            userId = message.senderId,
            name = message.senderName,
            avatarUrl = message.senderAvatar,
            permissionLevel = when {
                message.senderId == state.ownerId -> 100
                message.senderId in state.adminIds -> 2
                else -> 0
            }
        )
        val shouldFetch = chatType == 2 && message.senderType != 3 && cached == null
        avatarMemberJob?.cancel()
        avatarMemberJob = null
        _avatarMenuState.value = AvatarMenuState(
            target = message,
            member = member,
            isLoadingMember = shouldFetch
        )
        if (shouldFetch) {
            avatarMemberJob = viewModelScope.launch {
                val fetched = fetchAvatarMember(message)
                _avatarMenuState.update { current ->
                    if (current.target?.msgId != message.msgId) {
                        current
                    } else {
                        current.copy(
                            member = fetched ?: current.member,
                            isLoadingMember = false
                        )
                    }
                }
            }
        }
    }

    fun closeAvatarMenu(expectedMsgId: String? = null) {
        if (expectedMsgId != null && _avatarMenuState.value.target?.msgId != expectedMsgId) return
        avatarMemberJob?.cancel()
        avatarMemberJob = null
        _avatarMenuState.value = AvatarMenuState()
    }

    private suspend fun fetchAvatarMember(message: MessageItem): GroupMember? {
        val byName = groupMemberRepository.listMembers(
            token = token,
            groupId = chatId,
            page = 1,
            size = 50,
            keywords = message.senderName
        ).getOrNull()?.firstOrNull { it.userId == message.senderId }
        if (byName != null) return byName
        return groupMemberRepository.listMembers(
            token = token,
            groupId = chatId,
            page = 1,
            size = 50,
            keywords = message.senderId
        ).getOrNull()?.firstOrNull { it.userId == message.senderId }
    }

    private fun canManageAvatarMember(member: GroupMember): Boolean {
        val target = _avatarMenuState.value.target ?: return false
        return chatType == 2 &&
                _uiState.value.permissionLevel >= 2 &&
                member.permissionLevel != 100 &&
                target.senderId != currentUserId &&
                target.senderType != 3
    }

    private fun canSetAvatarAdmin(member: GroupMember): Boolean {
        val target = _avatarMenuState.value.target ?: return false
        return chatType == 2 &&
                _uiState.value.permissionLevel == 100 &&
                member.permissionLevel != 100 &&
                target.senderId != currentUserId &&
                target.senderType != 3
    }

    fun requestAvatarGag() {
        if (_avatarMenuState.value.isLoadingMember) return
        val member = _avatarMenuState.value.member ?: return
        if (!canManageAvatarMember(member)) return
        _memberActionState.update { it.copy(gagTarget = member, showGagDialog = true) }
        closeAvatarMenu()
    }

    fun requestAvatarAdminToggle() {
        if (_avatarMenuState.value.isLoadingMember) return
        val member = _avatarMenuState.value.member ?: return
        if (!canSetAvatarAdmin(member)) return
        _memberActionState.update { it.copy(adminTarget = member, showAdminConfirm = true) }
        closeAvatarMenu()
    }

    fun dismissMemberActionDialogs() {
        _memberActionState.value = ChatMemberActionState()
    }

    fun confirmGagMember(duration: Int) {
        val target = _memberActionState.value.gagTarget ?: return
        dismissMemberActionDialogs()
        viewModelScope.launch {
            groupRepository.gagMember(token, chatId, target.userId, duration)
                .onSuccess {
                    val isGag = duration != 0
                    _uiState.update { state ->
                        state.copy(
                            groupMembers = state.groupMembers.copy(
                                members = state.groupMembers.members.map { member ->
                                    if (member.userId == target.userId) {
                                        member.copy(isGag = isGag)
                                    } else {
                                        member
                                    }
                                }
                            )
                        )
                    }
                    _avatarMenuState.update { state ->
                        val member = state.member
                        if (member != null && member.userId == target.userId) {
                            state.copy(member = member.copy(isGag = isGag))
                        } else {
                            state
                        }
                    }
                    _toastMessage.emit("${target.name} ${if (isGag) "已禁言" else "已取消禁言"}")
                }
                .onFailure { error ->
                    _toastMessage.emit(error.message ?: "禁言操作失败")
                }
        }
    }

    fun confirmAdminToggle() {
        val target = _memberActionState.value.adminTarget ?: return
        if (chatType != 2 || _uiState.value.permissionLevel != 100 || target.permissionLevel == 100) {
            dismissMemberActionDialogs()
            return
        }
        val makeAdmin = target.permissionLevel != 2
        dismissMemberActionDialogs()
        viewModelScope.launch {
            groupRepository.setAdmin(token, chatId, target.userId, makeAdmin)
                .onSuccess {
                    val newLevel = if (makeAdmin) 2 else 0
                    _uiState.update { state ->
                        state.copy(
                            adminIds = if (makeAdmin) {
                                state.adminIds + target.userId
                            } else {
                                state.adminIds - target.userId
                            },
                            groupMembers = state.groupMembers.copy(
                                members = state.groupMembers.members.map { member ->
                                    if (member.userId == target.userId) {
                                        member.copy(permissionLevel = newLevel)
                                    } else {
                                        member
                                    }
                                }
                            )
                        )
                    }
                    _avatarMenuState.update { state ->
                        val member = state.member
                        if (member != null && member.userId == target.userId) {
                            state.copy(member = member.copy(permissionLevel = newLevel))
                        } else {
                            state
                        }
                    }
                    _toastMessage.emit("${target.name} ${if (makeAdmin) "已设为管理员" else "已取消管理员"}")
                }
                .onFailure { error ->
                    _toastMessage.emit(error.message ?: "设置管理员失败")
                }
        }
    }

    fun loadGroupMembers(refresh: Boolean = false) {
        val state = _uiState.value.groupMembers
        if (state.isLoading) return
        if (!refresh && !state.hasMore) return

        val keyword = _uiState.value.mentionPicker.keyword
        val page = if (refresh) 1 else state.page + 1
        _uiState.update { it.copy(groupMembers = it.groupMembers.copy(isLoading = true)) }
        viewModelScope.launch(Dispatchers.IO) {
            groupMemberRepository.listMembers(token, chatId, page = page, keywords = keyword)
                .onSuccess { members ->
                    _uiState.update {
                        val existing = if (refresh) emptyList() else it.groupMembers.members
                        val existingIds = existing.map { m -> m.userId }.toSet()
                        val merged = existing + members.filter { m -> m.userId !in existingIds }
                        it.copy(
                            groupMembers = it.groupMembers.copy(
                                isLoading = false,
                                members = merged,
                                page = page,
                                hasMore = members.isNotEmpty()
                            )
                        )
                    }
                }
                .onFailure { e ->
                    Log.e(TAG, "Failed to load group members", e)
                    _uiState.update { it.copy(groupMembers = it.groupMembers.copy(isLoading = false)) }
                    _toastMessage.emit("加载群成员失败: ${e.message}")
                }
        }
    }

    fun searchMentionMembers(keyword: String) {
        _uiState.update { state ->
            state.copy(
                mentionPicker = state.mentionPicker.copy(keyword = keyword)
            )
        }
        mentionSearchJob?.cancel()
        mentionSearchJob = viewModelScope.launch {
            delay(300)
            _uiState.update { state ->
                state.copy(
                    groupMembers = state.groupMembers.copy(
                        page = 0,
                        hasMore = true,
                        isLoading = false
                    )
                )
            }
            loadGroupMembers(refresh = true)
        }
    }

    fun mentionUser(userId: String, name: String) {
        if (chatType != 2 || name.isEmpty()) return
        _uiState.update { state ->
            if (MentionUtils.mentionedUserIds(state.inputText, state.mentions).contains(userId)) {
                state
            } else {
                val result = MentionUtils.insertMention(
                    text = state.inputText,
                    mentions = state.mentions,
                    userId = userId,
                    displayName = name
                )
                state.copy(
                    inputText = result.text,
                    mentions = result.mentions,
                    inputSelectionStart = result.selection.start,
                    inputSelectionEnd = result.selection.end
                )
            }
        }
    }

    fun showMentionPicker(triggerPos: Int = -1) {
        if (chatType != 2) return
        _uiState.update {
            it.copy(
                mentionPicker = MentionPickerState(
                    isVisible = true,
                    triggerPos = triggerPos,
                    keyword = ""
                )
            )
        }
        if (_uiState.value.groupMembers.members.isEmpty()) {
            loadGroupMembers(refresh = true)
        }
    }

    fun hideMentionPicker() {
        mentionSearchJob?.cancel()
        _uiState.update { it.copy(mentionPicker = MentionPickerState()) }
    }

    fun selectMention(member: GroupMember) {
        _uiState.update { state ->
            val result = MentionUtils.insertMention(
                text = state.inputText,
                mentions = state.mentions,
                userId = member.userId,
                displayName = member.name,
                triggerPos = state.mentionPicker.triggerPos
            )
            state.copy(
                inputText = result.text,
                mentions = result.mentions,
                inputSelectionStart = result.selection.start,
                inputSelectionEnd = result.selection.end,
                mentionPicker = MentionPickerState()
            )
        }
    }

    fun topExpression(id: Int) {
        viewModelScope.launch {
            expressionRepository.topExpression(token, id)
                .onSuccess {
                    _toastMessage.emit("置顶成功")
                    refreshExpressions()
                }
                .onFailure {
                    _toastMessage.emit(it.message ?: "置顶失败")
                }
        }
    }

    private suspend fun refreshExpressions() {
        expressionRepository.getExpressionList(token).onSuccess { list ->
            _stickerPanel.update { it.copy(expressions = list) }
        }
    }

    fun appendEmojiToInput(emoji: String) {
        val state = _uiState.value
        val newText = state.inputText + emoji
        _uiState.update {
            it.copy(
                inputText = newText,
                inputSelectionStart = newText.length,
                inputSelectionEnd = newText.length
            )
        }
        viewModelScope.launch {
            accountStorage.saveDraft(chatId, chatType, newText)
        }
    }

    fun createExpression(url: String) {
        viewModelScope.launch {
            expressionRepository.createExpression(
                token = token,
                url = url
            ).onSuccess {
                _toastMessage.emit("收藏成功")
            }.onFailure {
                _toastMessage.emit(it.message ?: "操作失败")
            }
        }
    }

    fun deleteExpression(id: Int) {
        viewModelScope.launch {
            expressionRepository.deleteExpression(
                token = token,
                id = id
            ).onSuccess {
                _stickerPanel.update { state ->
                    state.copy(
                        expressions = state.expressions.filterNot { it.id == id.toLong() }
                    )
                }
                _toastMessage.emit("取消收藏成功")
            }.onFailure {
                _toastMessage.emit(it.message ?: "操作失败")
            }
        }
    }

    fun getOpenedUnreadCount(): Int = openedUnreadCount

    fun getJumpTargetIndex(): Int = jumpTargetIndex

    fun shouldShowUnreadJumpButton(): Boolean =
        !hasJumpedToUnread && openedUnreadCount > 0 && jumpTargetIndex >= 0

    fun shouldConfirmUnreadJump(): Boolean =
        !hasJumpedToUnread && openedUnreadCount > UNREAD_JUMP_CONFIRM_THRESHOLD

    suspend fun jumpToUnread(onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }): Boolean {
        if (hasJumpedToUnread) return true
        if (openedUnreadCount <= 0) {
            hasJumpedToUnread = true
            return true
        }
        if (isJumping) return false

        isJumping = true
        try {
            val loadGeneration = historyLoadGeneration
            var safety = 0
            while (currentCoroutineContext().isActive && safety < 5000) {
                safety++
                if (loadGeneration != historyLoadGeneration) return false
                val list = _uiState.value.messages
                if (list.isEmpty()) break
                if (openedUnreadCount <= list.size) break
                if (!_uiState.value.hasMore) break
                onProgress(list.size, openedUnreadCount)
                val before = list.size
                historyLoadMutex.withLock {
                    if (loadGeneration != historyLoadGeneration) return false
                    loadOlderMessagesUntil()
                }
                if (loadGeneration != historyLoadGeneration) return false
                if (_uiState.value.messages.size - before <= 0) break
            }

            val list = _uiState.value.messages
            if (list.isEmpty()) {
                hasJumpedToUnread = true
                return true
            }
            val target = (openedUnreadCount - 1).coerceIn(0, list.size - 1)
            jumpTargetIndex = target
            onProgress(target, openedUnreadCount)
            hasJumpedToUnread = true
            return true
        } finally {
            isJumping = false
        }
    }

    fun isJumpedToUnread(): Boolean = hasJumpedToUnread
}

sealed class ButtonEvent {
    data class OpenUrl(val url: String) : ButtonEvent()
    data class CopyText(val text: String) : ButtonEvent()
}

data class RecallDialogState(
    val isOpen: Boolean = false,
    val msgId: String? = null,
    val batchMsgIds: List<String> = emptyList(),
    val isSubmitting: Boolean = false
)

internal fun List<MessageItem>.withRecalledMessage(
    recalledMessage: MessageItem,
    actor: RecallActor? = null
): List<MessageItem> {
    return map { existing ->
        if (existing.msgId != recalledMessage.msgId) return@map existing

        existing.copy(
            isRecalled = true,
            deleteTime = recalledMessage.deleteTime.takeIf { it > 0 } ?: existing.deleteTime,
            recalledById = actor?.id?.takeIf(String::isNotBlank)
                ?: recalledMessage.recalledById
                ?: existing.recalledById,
            recalledByName = actor?.name?.takeIf(String::isNotBlank)
                ?: recalledMessage.recalledByName
                ?: existing.recalledByName,
            updateTimestamp = maxOf(existing.updateTimestamp, recalledMessage.updateTimestamp)
        )
    }
}

data class StickerPanelState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isLoaded: Boolean = false,
    val expressions: List<ExpressionItem> = emptyList(),
    val stickerPacks: List<StickerPack> = emptyList()
)

fun computeDisplayItems(
    messages: List<MessageItem>,
    chatType: Int,
    ownerId: String?,
    adminIds: Set<String>
): List<MessageDisplayItem> {
    val visibleMessages = RickkobeSplitProtocol.displayMessages(messages)
    return visibleMessages.mapIndexed { index, message ->
        val newer = visibleMessages.getOrNull(index - 1)
        val older = visibleMessages.getOrNull(index + 1)

        val isFirstFromSender = newer == null
                || newer.contentType == MessageItem.CONTENT_TYPE_TIP
                || newer.senderId != message.senderId

        val isLastFromSender = older == null
                || older.contentType == MessageItem.CONTENT_TYPE_TIP
                || older.senderId != message.senderId

        val roleLabel: String? = when {
            chatType != 2 || message.senderType == 3 -> null
            message.senderId == ownerId -> "群主"
            message.senderId in adminIds -> "管理员"
            else -> null
        }

        MessageDisplayItem(
            message = message,
            isFirstFromSender = isFirstFromSender,
            isLastFromSender = isLastFromSender,
            roleLabel = roleLabel
        )
    }
}
