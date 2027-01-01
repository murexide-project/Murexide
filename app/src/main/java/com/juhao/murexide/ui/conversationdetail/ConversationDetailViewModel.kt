package com.juhao.murexide.ui.conversationdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.BotItem
import com.juhao.murexide.data.ContactItem
import com.juhao.murexide.data.ConversationDetail
import com.juhao.murexide.data.ConversationDetailUiState
import com.juhao.murexide.data.ExtraRemarkItem
import com.juhao.murexide.data.GroupBotPermission
import com.juhao.murexide.data.GroupMember
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.withCachedMuteState
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.repository.BotRepository
import com.juhao.murexide.repository.ChatBackgroundRepository
import com.juhao.murexide.repository.CommunityRepository
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.repository.FriendRepository
import com.juhao.murexide.repository.GroupMemberRepository
import com.juhao.murexide.repository.GroupRepository
import com.juhao.murexide.repository.InstructionRepository
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.repository.ShareRepository
import com.juhao.murexide.repository.StickerDirectoryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShareLinkDialogState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val url: String = "",
    val chatName: String = "",
    val chatType: Int = 0,
    val error: String? = null
)

data class BackgroundUploadState(
    val isUploading: Boolean = false,
    val error: String? = null
)

data class InviteFriendState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val friends: List<ContactItem> = emptyList(),
    val loadError: String? = null,
    val invitingFriendId: String? = null,
    val inviteError: String? = null
)

class ConversationDetailViewModel(
    val token: String,
    private val chatId: String,
    private val chatType: Int,
    fallbackName: String = "",
    fallbackAvatar: String = "",
    private val repository: ConversationDetailRepository = ConversationDetailRepository(),
    private val friendRepository: FriendRepository = FriendRepository(),
    private val memberRepository: GroupMemberRepository = GroupMemberRepository(),
    private val groupRepository: GroupRepository = GroupRepository(),
    private val instructionRepository: InstructionRepository = InstructionRepository(),
    private val messageRepository: MessageRepository = MessageRepository(),
    private val communityRepository: CommunityRepository = CommunityRepository(token),
    private val shareRepository: ShareRepository = ShareRepository(),
    private val botRepository: BotRepository = BotRepository(),
    private val backgroundRepository: ChatBackgroundRepository = ChatBackgroundRepository(),
    private val stickerDirectoryRepository: StickerDirectoryRepository = StickerDirectoryRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ConversationDetailUiState(
            isLoading = true,
            detail = ConversationDetail(
                chatId = chatId,
                chatType = chatType,
                name = fallbackName,
                avatarUrl = fallbackAvatar
            )
        )
    )
    val uiState: StateFlow<ConversationDetailUiState> = _uiState.asStateFlow()

    private val _shareState = MutableStateFlow(ShareLinkDialogState())
    val shareState: StateFlow<ShareLinkDialogState> = _shareState.asStateFlow()

    private val _backgroundUploadState = MutableStateFlow(BackgroundUploadState())
    val backgroundUploadState: StateFlow<BackgroundUploadState> = _backgroundUploadState.asStateFlow()

    private val _inviteFriendState = MutableStateFlow(InviteFriendState())
    val inviteFriendState = _inviteFriendState.asStateFlow()
    private var loadInviteFriendsJob: Job? = null

    fun loadInviteFriends() {
        if (chatType != 2 || _uiState.value.isAdded != true) return
        if (_inviteFriendState.value.isLoading || _inviteFriendState.value.invitingFriendId != null) return
        _inviteFriendState.value = InviteFriendState(isOpen = true, isLoading = true)
        loadInviteFriendsJob = viewModelScope.launch {
            friendRepository.getAddressBook(token).fold(
                onSuccess = { groups ->
                    val friends = groups.flatMap { it.contacts }
                        .filter { it.chatType == 1 && it.chatId.isNotBlank() }
                        .distinctBy { it.chatId }
                    _inviteFriendState.update { it.copy(isLoading = false, friends = friends) }
                },
                onFailure = { error ->
                    _inviteFriendState.update {
                        it.copy(isLoading = false, loadError = error.message ?: "加载好友失败")
                    }
                }
            )
        }
    }

    fun closeInviteFriends() {
        if (_inviteFriendState.value.invitingFriendId != null) return
        loadInviteFriendsJob?.cancel()
        _inviteFriendState.value = InviteFriendState()
    }

    fun inviteFriend(friendId: String) {
        val current = _inviteFriendState.value
        if (chatType != 2 || _uiState.value.isAdded != true || !current.isOpen || current.isLoading ||
            current.invitingFriendId != null || current.friends.none { it.chatId == friendId }
        ) return
        _inviteFriendState.value = current.copy(invitingFriendId = friendId, inviteError = null)
        viewModelScope.launch {
            friendRepository.inviteFriendToGroup(token, friendId, chatId).fold(
                onSuccess = {
                    _inviteFriendState.value = InviteFriendState()
                    _uiState.update { it.copy(message = "邀请已发送") }
                },
                onFailure = { error ->
                    _inviteFriendState.update {
                        it.copy(invitingFriendId = null, inviteError = error.message ?: "邀请好友失败")
                    }
                }
            )
        }
    }

    private var memberSearchJob: Job? = null

    init {
        loadDetail()
        if (chatType == 1) {
            loadCreatedBoards()
            loadCreatedStickerPacks()
            checkBlockStatus()
        }
        checkAdded()
    }

    private fun checkBlockStatus() {
        if (chatType != 1 || token.isBlank()) return
        viewModelScope.launch {
            friendRepository.getBlacklist(token).onSuccess { list ->
                val blocked = list.any { it.userId == chatId }
                _uiState.update { it.copy(isBlocked = blocked) }
            }
        }
    }

    fun openRemarkSheet() {
        if (chatType != 1 || _uiState.value.isSavingRemark) return
        _uiState.update { it.copy(showRemarkSheet = true) }
    }

    fun closeRemarkSheet() {
        if (_uiState.value.isSavingRemark) return
        _uiState.update { it.copy(showRemarkSheet = false) }
    }

    fun saveFriendRemark(
        remarkName: String,
        phoneNumber: String,
        extraRemarks: List<ExtraRemarkItem>
    ) {
        if (chatType != 1 || _uiState.value.isSavingRemark) return
        val cleanedExtras = extraRemarks
            .map { ExtraRemarkItem(it.key.trim(), it.value.trim()) }
            .filter { it.key.isNotEmpty() || it.value.isNotEmpty() }
        _uiState.update { it.copy(isSavingRemark = true) }
        viewModelScope.launch {
            friendRepository.editFriendRemark(
                token = token,
                chatId = chatId,
                remarkName = remarkName,
                phoneNumber = phoneNumber,
                extraRemarks = cleanedExtras
            ).onSuccess {
                _uiState.update { state ->
                    state.copy(
                        isSavingRemark = false,
                        showRemarkSheet = false,
                        detail = state.detail?.copy(
                            remarkName = remarkName.trim().takeIf { it.isNotEmpty() },
                            remarkPhone = phoneNumber.trim().takeIf { it.isNotEmpty() },
                            extraRemarks = cleanedExtras
                        ),
                        message = "备注已保存"
                    )
                }
                loadDetail()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSavingRemark = false,
                        message = error.message ?: "保存备注失败"
                    )
                }
            }
        }
    }

    fun toggleBlockUser() {
        if (chatType != 1 || _uiState.value.isUpdatingBlock) return
        val currentlyBlocked = _uiState.value.isBlocked
        _uiState.update { it.copy(isUpdatingBlock = true) }
        viewModelScope.launch {
            val detail = _uiState.value.detail
            val action = if (currentlyBlocked) {
                friendRepository.unblockUser(token, chatId)
            } else {
                friendRepository.blockUser(
                    token = token,
                    userId = chatId,
                    name = detail?.remarkName?.takeIf { it.isNotBlank() } ?: detail?.name.orEmpty(),
                    avatarUrl = detail?.avatarUrl.orEmpty()
                )
            }
            action.onSuccess {
                val nowBlocked = !currentlyBlocked
                _uiState.update {
                    it.copy(
                        isBlocked = nowBlocked,
                        isUpdatingBlock = false,
                        message = if (nowBlocked) "已加入黑名单" else "已移出黑名单"
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isUpdatingBlock = false,
                        message = error.message ?: "黑名单操作失败"
                    )
                }
            }
        }
    }

    fun openShareDialog() {
        val detail = _uiState.value.detail ?: return
        _shareState.value = ShareLinkDialogState(
            isOpen = true,
            isLoading = true,
            chatName = detail.name,
            chatType = detail.chatType
        )
        viewModelScope.launch {
            shareRepository.createShareLink(
                token = token,
                chatId = detail.chatId,
                chatType = detail.chatType,
                chatName = detail.name
            ).onSuccess { created ->
                val url = "https://yhfx.jwznb.com/share?key=${created.key}&ts=${created.ts}"
                _shareState.update {
                    it.copy(isLoading = false, url = url)
                }
            }.onFailure { error ->
                _shareState.update {
                    it.copy(isLoading = false, error = error.message ?: "创建分享链接失败")
                }
            }
        }
    }

    fun closeShareDialog() {
        _shareState.value = ShareLinkDialogState()
    }

    fun loadDetail() {
        viewModelScope.launch {
            val accountId = LocalCache.currentAccountId()
            val cachedMuteState = accountId?.let {
                LocalCache.getCachedConversation(it, chatId, chatType)
                    ?.let { conversation -> conversation.doNotDisturb == 1 }
            }
            val cached = repository.getCachedDetail(chatId, chatType)
                ?.withCachedMuteState(cachedMuteState)
            if (cached != null) {
                _uiState.update { it.copy(isLoading = false, detail = cached, error = null) }
            } else {
                _uiState.update { it.copy(isLoading = true, error = null) }
            }
            if (accountId == null) return@launch

            repository.getDetail(token, chatId, chatType)
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            detail = detail.withCachedMuteState(cachedMuteState),
                            error = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(error = error.message) }
                }
        }
    }

    private fun checkAdded() {
        viewModelScope.launch {
            friendRepository.isAdded(token, chatId, chatType)
                .onSuccess { added ->
                    _uiState.update { it.copy(isAdded = added) }
                    if (added) loadAddedContent()
                }
        }
    }

    private fun loadAddedContent() {
        if (chatType == 2) {
            loadMembers()
            loadGroupBots()
        }
    }

    fun addChat() {
        val state = _uiState.value
        if (state.isAdding) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAdding = true) }
            friendRepository.apply(token, chatId, chatType)
                .onSuccess { response ->
                    val detail = state.detail
                    when (response.code) {
                        1 -> {
                            val added = detail?.chatType == 3 || (detail?.chatType == 2 && detail.directJoin)
                            _uiState.update {
                                it.copy(
                                    isAdding = false,
                                    isAdded = if (added) true else it.isAdded,
                                    message = when {
                                        detail?.chatType == 3 -> "已添加机器人"
                                        added -> "已加入群聊"
                                        else -> "已发送申请"
                                    }
                                )
                            }
                            if (added) loadAddedContent()
                        }
                        -9 -> {
                            _uiState.update { it.copy(isAdding = false, isAdded = true, message = "你已在群聊中") }
                            loadAddedContent()
                        }
                        else -> _uiState.update { it.copy(isAdding = false, message = response.msg) }
                    }
                }
                .onFailure { error -> _uiState.update { it.copy(isAdding = false, message = error.message ?: "添加失败") } }
        }
    }

    fun selectTab(index: Int) {
        val maxTab = if (chatType == 2) 3 else 0
        if (index !in 0..maxTab) return
        _uiState.update { it.copy(selectedTab = index) }
        val mediaTab = if (chatType == 2) 2 else 0
        if (index == mediaTab && _uiState.value.mediaMessages.isEmpty()) {
            loadMoreHistory()
        }
    }

    fun searchMembers(keyword: String) {
        val state = _uiState.value
        if (state.memberKeyword == keyword) return
        _uiState.update { it.copy(memberKeyword = keyword) }
        memberSearchJob?.cancel()
        memberSearchJob = viewModelScope.launch {
            delay(300)
            loadMembers(refresh = true)
        }
    }

    fun loadMembers(refresh: Boolean = false) {
        val current = _uiState.value
        if (chatType != 2 || current.isAdded != true || current.isLoadingMembers ||
            current.isLoadingMoreMembers || (!refresh && !current.hasMoreMembers)
        ) return
        val page = if (refresh) 1 else current.membersPage
        val keyword = current.memberKeyword
        _uiState.update {
            it.copy(
                isLoadingMembers = page == 1,
                isLoadingMoreMembers = page > 1,
                members = if (page == 1) emptyList() else it.members,
                membersPage = page,
                hasMoreMembers = true
            )
        }
        viewModelScope.launch {
            memberRepository.listMembers(token, chatId, page = page, keywords = keyword)
                .onSuccess { pageItems ->
                    _uiState.update {
                        val merged = (if (page == 1) emptyList() else it.members)
                            .plus(pageItems)
                            .distinctBy(GroupMember::userId)
                        it.copy(
                            members = merged,
                            isLoadingMembers = false,
                            isLoadingMoreMembers = false,
                            membersPage = page + 1,
                            hasMoreMembers = pageItems.size >= 50,
                            error = null
                        )
                    }
                }.onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingMembers = false,
                            isLoadingMoreMembers = false,
                            error = error.message ?: "成员加载失败",
                            message = error.message ?: "成员加载失败"
                        )
                    }
                }
        }
    }

    fun loadGroupBots(refresh: Boolean = false) {
        val current = _uiState.value
        if (chatType != 2 || current.isAdded != true || current.isLoadingGroupBots ||
            (!refresh && current.hasLoadedGroupBots)
        ) return
        _uiState.update { it.copy(isLoadingGroupBots = true) }
        viewModelScope.launch {
            instructionRepository.getGroupBots(token, chatId).onSuccess { (bots, _) ->
                _uiState.update {
                    it.copy(
                        groupBots = bots,
                        isLoadingGroupBots = false,
                        hasLoadedGroupBots = true
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoadingGroupBots = false,
                        hasLoadedGroupBots = true,
                        message = error.message ?: "机器人加载失败"
                    )
                }
            }
        }
    }

    fun loadMoreHistory() {
        val initial = _uiState.value
        if (chatType !in 1..3 || initial.isAdded != true || initial.isLoadingHistory ||
            !initial.hasMoreHistory
        ) return
        val mediaTab = if (chatType == 2) 2 else 0
        if (initial.selectedTab != mediaTab) return
        _uiState.update { it.copy(isLoadingHistory = true) }
        viewModelScope.launch {
            var anchor = initial.historyAnchorMessageId
            var hasMore = true
            var media = initial.mediaMessages
            val existingCount = media.size

            while (hasMore && media.size == existingCount) {
                val result = messageRepository.getMessageList(
                    token = token,
                    chatId = chatId,
                    chatType = chatType,
                    msgId = anchor
                )
                val page = result.getOrElse { error ->
                    _uiState.update { it.copy(isLoadingHistory = false, message = error.message ?: "消息加载失败") }
                    return@launch
                }
                media = (media + page.filter { message ->
                    !message.isRecalled && message.contentType in setOf(
                        MessageItem.CONTENT_TYPE_IMAGE,
                        MessageItem.CONTENT_TYPE_VIDEO
                    )
                }).distinctBy(MessageItem::msgId)
                    .sortedWith(compareByDescending<MessageItem> { it.timestamp }.thenByDescending { it.msgSeq })
                val nextAnchor = page.lastOrNull()?.msgId?.takeIf { it.isNotBlank() }
                hasMore = page.size >= HISTORY_PAGE_SIZE && nextAnchor != null && nextAnchor != anchor
                anchor = nextAnchor
                _uiState.update {
                    it.copy(
                        mediaMessages = media,
                        historyAnchorMessageId = anchor,
                        hasMoreHistory = hasMore
                    )
                }
            }
            _uiState.update { it.copy(isLoadingHistory = false) }
        }
    }

    fun loadCreatedBoards() {
        val current = _uiState.value
        if (chatType != 1 || current.isLoadingCreatedBoards || current.hasLoadedCreatedBoards) return
        _uiState.update { it.copy(isLoadingCreatedBoards = true) }
        viewModelScope.launch {
            communityRepository.getBaListByCreate(chatId)
                .onSuccess { boards ->
                    _uiState.update {
                        it.copy(
                            createdBoards = boards,
                            isLoadingCreatedBoards = false,
                            hasLoadedCreatedBoards = true
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingCreatedBoards = false,
                            message = error.message ?: "获取创建的板块失败"
                        )
                    }
                }
        }
    }

    fun loadCreatedStickerPacks() {
        val current = _uiState.value
        if (chatType != 1 || current.isLoadingCreatedStickerPacks || current.hasLoadedCreatedStickerPacks) return
        _uiState.update { it.copy(isLoadingCreatedStickerPacks = true) }
        viewModelScope.launch {
            stickerDirectoryRepository.getUserPacks(userId = chatId, limit = 50)
                .onSuccess { page ->
                    val packs = page.items.distinctBy { it.id }
                    val initialCovers = buildMap {
                        packs.forEach { pack ->
                            val cachedUrl = stickerDirectoryRepository.getCachedPackStickers(pack.id)
                                ?.firstOrNull()?.url?.takeIf { it.isNotBlank() }
                            if (cachedUrl != null) {
                                put(pack.id, cachedUrl)
                            }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            createdStickerPacks = packs,
                            createdStickerPackCovers = it.createdStickerPackCovers + initialCovers,
                            isLoadingCreatedStickerPacks = false,
                            hasLoadedCreatedStickerPacks = true
                        )
                    }
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isLoadingCreatedStickerPacks = false,
                            hasLoadedCreatedStickerPacks = true
                        )
                    }
                }
        }
    }

    fun ensureStickerPackCoversLoaded() {
        val packs = _uiState.value.createdStickerPacks
        if (packs.isEmpty()) return
        val existingCovers = _uiState.value.createdStickerPackCovers
        packs.forEach { pack ->
            if (pack.stickerCount > 0 && !existingCovers.containsKey(pack.id)) {
                viewModelScope.launch {
                    stickerDirectoryRepository.getPackStickers(pack.id)
                        .onSuccess { items ->
                            val firstUrl = items.firstOrNull()?.url?.takeIf { it.isNotBlank() }
                            if (firstUrl != null) {
                                _uiState.update { state ->
                                    state.copy(
                                        createdStickerPackCovers = state.createdStickerPackCovers + (pack.id to firstUrl)
                                    )
                                }
                            }
                        }
                }
            }
        }
    }

    fun toggleMute() {
        val detail = _uiState.value.detail ?: return
        if (chatType !in 1..3) return
        val targetMuted = !detail.doNotDisturb
        _uiState.update { it.copy(detail = detail.copy(doNotDisturb = targetMuted)) }
        viewModelScope.launch {
            friendRepository.setNoNotify(token, chatId, targetMuted).onSuccess {
                LocalCache.currentAccountId()?.let { accountId ->
                    LocalCache.setConversationMuted(accountId, chatId, chatType, targetMuted)
                }
                _uiState.update { it.copy(message = if (targetMuted) "已静音" else "已取消静音") }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        message = error.message ?: "修改免打扰失败"
                    )
                }
            }
        }
    }

    fun setChatBackground(fileName: String) {
        viewModelScope.launch {
            _backgroundUploadState.update { it.copy(isUploading = true, error = null) }
            backgroundRepository.editBackground(
                token = token,
                userId = LocalCache.currentAccountId().orEmpty(),
                chatId = chatId,
                fileName = fileName
            ).onSuccess {
                _backgroundUploadState.update { it.copy(isUploading = false) }
                _uiState.update { it.copy(message = "背景已更新") }
            }.onFailure { error ->
                _backgroundUploadState.update {
                    it.copy(isUploading = false, error = error.message)
                }
                _uiState.update { it.copy(message = error.message ?: "设置背景失败") }
            }
        }
    }

    fun clearBackgroundError() = _backgroundUploadState.update { it.copy(error = null) }

    fun requestKickMember(member: GroupMember) {
        if (!canManageMember(member)) return
        _uiState.update { it.copy(kickTarget = member, showKickConfirm = true) }
    }

    fun requestGagMember(member: GroupMember) {
        if (!canManageMember(member)) return
        _uiState.update { it.copy(gagTarget = member, showGagDialog = true) }
    }

    fun requestAdminToggle(member: GroupMember) {
        if (!canSetAdmin(member)) return
        _uiState.update { it.copy(adminTarget = member, showAdminConfirm = true) }
    }

    fun dismissMemberActionDialogs() = _uiState.update {
        it.copy(
            kickTarget = null,
            gagTarget = null,
            adminTarget = null,
            showKickConfirm = false,
            showGagDialog = false,
            showAdminConfirm = false
        )
    }

    fun confirmKickMember() {
        val target = _uiState.value.kickTarget ?: return
        dismissMemberActionDialogs()
        viewModelScope.launch {
            groupRepository.removeMember(token, chatId, target.userId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            members = state.members.filterNot { it.userId == target.userId },
                            message = "已踢出 ${target.name}"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(message = error.message ?: "踢出群聊失败") }
                }
        }
    }

    fun confirmGagMember(duration: Int) {
        val target = _uiState.value.gagTarget ?: return
        dismissMemberActionDialogs()
        viewModelScope.launch {
            groupRepository.gagMember(token, chatId, target.userId, duration)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            members = state.members.map {
                                if (it.userId == target.userId) it.copy(isGag = duration != 0) else it
                            },
                            message = "${target.name} ${if (duration == 0) "已取消禁言" else "已禁言"}"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(message = error.message ?: "禁言操作失败") }
                }
        }
    }

    fun confirmAdminToggle() {
        val target = _uiState.value.adminTarget ?: return
        if (!canSetAdmin(target)) {
            dismissMemberActionDialogs()
            return
        }
        val makeAdmin = target.permissionLevel != 2
        dismissMemberActionDialogs()
        viewModelScope.launch {
            groupRepository.setAdmin(token, chatId, target.userId, makeAdmin)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            members = state.members.map { member ->
                                if (member.userId == target.userId) {
                                    member.copy(permissionLevel = if (makeAdmin) 2 else 0)
                                } else {
                                    member
                                }
                            },
                            message = "已${if (makeAdmin) "设置" else "取消"}${target.name}的管理员权限"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(message = error.message ?: "管理员设置失败") }
                }
        }
    }

    fun requestRemoveBot(bot: BotItem) {
        if (!canManageBots()) return
        _uiState.update { it.copy(removeBotTarget = bot, showRemoveBotConfirm = true) }
    }

    fun requestBotPermission(bot: BotItem) {
        if (!canManageBots()) return
        _uiState.update {
            it.copy(
                botPermissionTarget = bot,
                showBotPermissionDialog = true,
                isLoadingBotPermission = true,
                botPermission = GroupBotPermission()
            )
        }
        viewModelScope.launch {
            botRepository.getGroupBotPermission(token, chatId, bot.id)
                .onSuccess { permission ->
                    _uiState.update {
                        it.copy(botPermission = permission, isLoadingBotPermission = false)
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingBotPermission = false,
                            showBotPermissionDialog = false,
                            botPermissionTarget = null,
                            message = error.message ?: "获取机器人权限失败"
                        )
                    }
                }
        }
    }

    fun dismissBotDialogs() = _uiState.update {
        it.copy(
            removeBotTarget = null,
            showRemoveBotConfirm = false,
            botPermissionTarget = null,
            showBotPermissionDialog = false,
            isLoadingBotPermission = false,
            botSettingsTarget = null,
            showBotSettingsDialog = false,
            isLoadingBotSettings = false,
            isSavingBotSettings = false,
            botSettingsItems = emptyList()
        )
    }

    fun confirmRemoveBot() {
        val target = _uiState.value.removeBotTarget ?: return
        dismissBotDialogs()
        viewModelScope.launch {
            groupRepository.removeBot(token, chatId, target.id)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            groupBots = state.groupBots.filterNot { it.id == target.id },
                            message = "已移除 ${target.name}"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(message = error.message ?: "移除机器人失败") }
                }
        }
    }

    fun updateBotPermission(permission: GroupBotPermission) =
        _uiState.update { it.copy(botPermission = permission) }

    fun saveBotPermission() {
        val state = _uiState.value
        val target = state.botPermissionTarget ?: return
        if (state.isSavingBotPermission) return
        _uiState.update { it.copy(isSavingBotPermission = true) }
        viewModelScope.launch {
            botRepository.editGroupBotPermission(token, chatId, target.id, state.botPermission)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSavingBotPermission = false,
                            botPermissionTarget = null,
                            showBotPermissionDialog = false,
                            message = "机器人权限已更新"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBotPermission = false,
                            message = error.message ?: "保存机器人权限失败"
                        )
                    }
                }
        }
    }

    /** 打开群机器人设置表单（/v1/bot/get-user-settings-json）。 */
    fun requestBotSettings(bot: BotItem) {
        if (!canManageBots()) return
        _uiState.update {
            it.copy(
                botSettingsTarget = bot,
                showBotSettingsDialog = true,
                isLoadingBotSettings = true,
                isSavingBotSettings = false,
                botSettingsItems = emptyList()
            )
        }
        viewModelScope.launch {
            botRepository.getUserSettingsJson(token, bot.id, chatId)
                .onSuccess { items ->
                    _uiState.update {
                        it.copy(botSettingsItems = items, isLoadingBotSettings = false)
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingBotSettings = false,
                            showBotSettingsDialog = false,
                            botSettingsTarget = null,
                            message = error.message ?: "获取机器人设置失败"
                        )
                    }
                }
        }
    }

    fun dismissBotSettings() = _uiState.update {
        it.copy(
            botSettingsTarget = null,
            showBotSettingsDialog = false,
            isLoadingBotSettings = false,
            isSavingBotSettings = false,
            botSettingsItems = emptyList()
        )
    }

    fun saveBotSettings(settingJson: String) {
        val state = _uiState.value
        val target = state.botSettingsTarget ?: return
        if (state.isSavingBotSettings) return
        _uiState.update { it.copy(isSavingBotSettings = true) }
        viewModelScope.launch {
            botRepository.sendGroupSettingJson(token, target.id, chatId, settingJson)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSavingBotSettings = false,
                            botSettingsTarget = null,
                            showBotSettingsDialog = false,
                            botSettingsItems = emptyList(),
                            message = "机器人设置已更新"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBotSettings = false,
                            message = error.message ?: "保存机器人设置失败"
                        )
                    }
                }
        }
    }

    private fun canManageBots(): Boolean {
        val detail = _uiState.value.detail
        if (chatType != 2 || (detail?.permissionLevel ?: 0) < 2) {
            _uiState.update { it.copy(message = "你没有管理机器人的权限") }
            return false
        }
        return true
    }

    private fun String.escapeHtml(): String = this
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    fun buildShareCardHtml(): String? {
        val detail = _uiState.value.detail ?: return null
        val type = when (detail.chatType) {
            1 -> "user"
            2 -> "group"
            3 -> "bot"
            else -> "user"
        }
        val avatar = detail.avatarUrl.escapeHtml()
        val name = detail.name.ifBlank { "会话" }.escapeHtml()
        val chatId = detail.chatId.escapeHtml()

        return buildString {
            append("<a href=\"yunhu://chat-add?id=$chatId&type=$type\" style=\"display:block;text-decoration:none;color:inherit;-webkit-tap-highlight-color:transparent;border:none;outline:none;\">")
            append("<table cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"max-width:280px;border-collapse:collapse;border:none;\"><tr>")
            append("<td style=\"width:44px;padding:0;vertical-align:middle;border:none;\">")
            append("<div style=\"width:44px;height:44px;border-radius:10px;overflow:hidden;border:none;outline:none;\">")
            append("<img src=\"$avatar\" width=\"44\" height=\"44\" style=\"display:block;width:44px;height:44px;min-width:44px;min-height:44px;max-width:44px;max-height:44px;border-radius:10px;object-fit:cover;border:0;outline:none;padding:0;margin:0;\" alt=\"\">")
            append("</div>")
            append("</td>")
            append("<td style=\"padding:0 0 0 10px;vertical-align:middle;border:none;\">")
            append("<div style=\"font-size:15px;font-weight:600;line-height:20px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;\">$name</div>")
            append("<div style=\"font-size:12px;line-height:16px;margin-top:2px;opacity:0.65;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;\">点击查看会话信息</div>")
            append("</td>")
            append("</tr></table>")
            append("</a>")
        }
    }

    private fun canManageMember(member: GroupMember): Boolean {
        val detail = _uiState.value.detail
        return when {
            chatType != 2 || (detail?.permissionLevel ?: 0) < 2 -> {
                _uiState.update { it.copy(message = "你没有管理成员的权限") }
                false
            }
            member.permissionLevel == 100 -> {
                _uiState.update { it.copy(message = "不能操作群主") }
                false
            }
            else -> true
        }
    }

    private fun canSetAdmin(member: GroupMember): Boolean {
        val detail = _uiState.value.detail
        return when {
            chatType != 2 || detail?.permissionLevel != 100 -> {
                _uiState.update { it.copy(message = "仅群主可设置管理员") }
                false
            }
            member.permissionLevel == 100 -> {
                _uiState.update { it.copy(message = "不能操作群主") }
                false
            }
            else -> true
        }
    }

    fun deleteChat() {
        if (_uiState.value.isLeaving) return
        _uiState.update { it.copy(isLeaving = true) }
        viewModelScope.launch {
            friendRepository.deleteFriend(token, chatId, type = chatType).onSuccess {
                LocalCache.currentAccountId()?.let { accountId ->
                    LocalCache.removeConversation(accountId, chatId, chatType)
                }
                _uiState.update { it.copy(isLeaving = false, hasLeft = true) }
            }.onFailure { error ->
                _uiState.update { it.copy(isLeaving = false, message = error.message ?: "操作失败") }
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private companion object {
        const val HISTORY_PAGE_SIZE = 20
    }
}
