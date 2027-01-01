package com.juhao.murexide.ui.conversationdetail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.GroupMember
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.repository.GroupMemberRepository
import com.juhao.murexide.repository.GroupRepository
import com.juhao.murexide.utils.QiniuUploader
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupSettingsUiState(
    val isLoading: Boolean = true,
    val name: String = "",
    val introduction: String = "",
    val avatarUrl: String = "",
    val directJoin: Boolean = false,
    val historyMsg: Boolean = false,
    val isPrivate: Boolean = false,
    val hideGroupMembers: Boolean = false,
    val myGroupNickname: String = "",
    val categoryName: String = "",
    val categoryId: Long = 0L,
    val permissionLevel: Int = 0, // 群主 100 / 管理员 2 / 普通 0
    val limitedMsgType: Set<Int> = emptySet(), // 被限制的消息类型
    val denyMembersUploadToGroupDisk: Boolean = false,
    val groupCode: String = "",
    val isMuteAll: Boolean = false,
    val autoDeleteMessageSeconds: Long = 0L,
    val recommendation: Boolean = false,
    val isSavingMuteAll: Boolean = false,
    val isSavingAutoDelete: Boolean = false,
    val isSavingRecommendation: Boolean = false,
    val isSavingDenyUpload: Boolean = false,
    val isSavingMsgTypeLimit: Boolean = false,
    val isSavingGroupCode: Boolean = false,
    val isUploadingAvatar: Boolean = false,
    val uploadProgress: Float = 0f,
    val isSaving: Boolean = false,
    // 转让群主与解散群聊
    val showTransferSheet: Boolean = false,
    val transferMembers: List<GroupMember> = emptyList(),
    val transferKeyword: String = "",
    val isLoadingTransferMembers: Boolean = false,
    val transferTarget: GroupMember? = null,
    val isTransferringOwner: Boolean = false,
    val showDismissConfirm: Boolean = false,
    val isDismissingGroup: Boolean = false
) {
    val isOwner: Boolean get() = permissionLevel == 100
    val canManage: Boolean get() = permissionLevel >= 2
}

class GroupSettingsViewModel(
    private val token: String,
    private val groupId: String,
    fallbackName: String = "",
    fallbackAvatar: String = "",
    private val repository: ConversationDetailRepository = ConversationDetailRepository(),
    private val groupRepository: GroupRepository = GroupRepository(),
    private val memberRepository: GroupMemberRepository = GroupMemberRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GroupSettingsUiState(name = fallbackName, avatarUrl = fallbackAvatar)
    )
    val uiState: StateFlow<GroupSettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<GroupSettingsEvent>()
    val events: SharedFlow<GroupSettingsEvent> = _events.asSharedFlow()

    private var transferSearchJob: Job? = null

    sealed class GroupSettingsEvent {
        data class ShowToast(val message: String) : GroupSettingsEvent()
        object Saved : GroupSettingsEvent()
        object GroupDismissed : GroupSettingsEvent()
    }

    init {
        loadDetail()
    }

    private fun loadDetail() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.getDetail(token, groupId, 2)
                .onSuccess { d ->
                    val nowSec = System.currentTimeMillis() / 1000L
                    val gagUntil = d.gagUntilTimestamp ?: 0L
                    val muteAllActive = gagUntil == -1L ||
                        (gagUntil in 1L..9_999_999_999L && gagUntil > nowSec) ||
                        (gagUntil >= 10_000_000_000L && gagUntil > System.currentTimeMillis())
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            name = d.name,
                            introduction = d.introduction,
                            avatarUrl = d.avatarUrl,
                            directJoin = d.directJoin,
                            historyMsg = d.historyMsg,
                            isPrivate = d.isPrivate,
                            hideGroupMembers = d.hideGroupMembers,
                            myGroupNickname = d.myGroupNickname ?: "",
                            categoryName = d.categoryName ?: "",
                            categoryId = d.categoryId ?: 0L,
                            permissionLevel = d.permissionLevel,
                            limitedMsgType = parseMsgTypes(d.limitedMsgType),
                            denyMembersUploadToGroupDisk = d.denyMembersUploadToGroupDisk,
                            groupCode = d.groupCode ?: "",
                            isMuteAll = muteAllActive,
                            autoDeleteMessageSeconds = d.autoDeleteMessage,
                            recommendation = d.recommendation
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false) }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "加载群信息失败"))
                }
        }
    }

    private fun parseMsgTypes(value: String): Set<Int> =
        value.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.toSet()

    fun updateName(value: String) = _uiState.update {
        if (it.canManage) it.copy(name = value) else it
    }
    fun updateIntroduction(value: String) = _uiState.update {
        if (it.canManage) it.copy(introduction = value) else it
    }
    fun toggleDirectJoin(value: Boolean) = _uiState.update {
        if (it.canManage) it.copy(directJoin = value) else it
    }
    fun toggleHistoryMsg(value: Boolean) = _uiState.update {
        if (it.canManage) it.copy(historyMsg = value) else it
    }
    fun togglePrivate(value: Boolean) = _uiState.update {
        if (it.canManage) it.copy(isPrivate = value) else it
    }
    fun toggleHideMembers(value: Boolean) = _uiState.update {
        if (it.canManage) it.copy(hideGroupMembers = value) else it
    }

    fun toggleDenyMembersUploadToGroupDisk(value: Boolean) {
        val state = _uiState.value
        if (!state.isOwner || state.isSavingDenyUpload) return
        _uiState.update { it.copy(denyMembersUploadToGroupDisk = value, isSavingDenyUpload = true) }
        viewModelScope.launch {
            groupRepository.setStopMemberUploadGroupFile(token, groupId, value)
                .onSuccess {
                    _uiState.update { it.copy(isSavingDenyUpload = false) }
                    _events.emit(
                        GroupSettingsEvent.ShowToast(
                            if (value) "已禁止成员上传到群云盘" else "已允许成员上传到群云盘"
                        )
                    )
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            denyMembersUploadToGroupDisk = state.denyMembersUploadToGroupDisk,
                            isSavingDenyUpload = false
                        )
                    }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun saveMsgTypeLimit(types: Set<Int>) {
        val state = _uiState.value
        if (!state.canManage || state.isSavingMsgTypeLimit) return
        _uiState.update { it.copy(isSavingMsgTypeLimit = true) }
        viewModelScope.launch {
            groupRepository.setMsgTypeLimit(token, groupId, types.sorted().joinToString(","))
                .onSuccess {
                    _uiState.update { it.copy(limitedMsgType = types, isSavingMsgTypeLimit = false) }
                    _events.emit(GroupSettingsEvent.ShowToast("消息类型限制已保存"))
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isSavingMsgTypeLimit = false) }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun saveGroupCode(value: String) {
        val state = _uiState.value
        if (!state.isOwner || state.isSavingGroupCode) return
        _uiState.update { it.copy(isSavingGroupCode = true) }
        viewModelScope.launch {
            groupRepository.editGroupKeyword(token, groupId, value.trim())
                .onSuccess {
                    _uiState.update { it.copy(groupCode = value.trim(), isSavingGroupCode = false) }
                    _events.emit(GroupSettingsEvent.ShowToast("群口令已保存"))
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isSavingGroupCode = false) }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun uploadAvatar(context: Context, uri: Uri) {
        if (!_uiState.value.canManage || _uiState.value.isUploadingAvatar) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingAvatar = true, uploadProgress = 0f) }
            val uploader = QiniuUploader(context = context, userToken = token)
            uploader.uploadFromUri(
                context = context,
                uri = uri,
                onProgress = { percent ->
                    _uiState.update { it.copy(uploadProgress = percent) }
                }
            ).onSuccess { response ->
                val avatarUrl = "https://chat-img.jwznb.com/${response.key}"
                _uiState.update { it.copy(isUploadingAvatar = false, avatarUrl = avatarUrl) }
                _events.emit(GroupSettingsEvent.ShowToast("头像已上传，保存后生效"))
            }.onFailure { e ->
                _uiState.update { it.copy(isUploadingAvatar = false) }
                _events.emit(GroupSettingsEvent.ShowToast("头像上传失败: ${e.message}"))
            }
        }
    }

    fun save() {
        val state = _uiState.value
        if (!state.canManage || state.isSaving || state.isUploadingAvatar) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }

            val result = repository.editGroup(
                token = token,
                groupId = groupId,
                name = state.name,
                introduction = state.introduction,
                avatarUrl = state.avatarUrl,
                directJoin = state.directJoin,
                historyMsg = state.historyMsg,
                isPrivate = state.isPrivate,
                hideGroupMembers = state.hideGroupMembers,
                categoryName = state.categoryName,
                categoryId = state.categoryId
            )

            result.onSuccess {
                _uiState.update { it.copy(isSaving = false) }
                _events.emit(GroupSettingsEvent.ShowToast("群设置已保存"))
                _events.emit(GroupSettingsEvent.Saved)
            }.onFailure { e ->
                _uiState.update { it.copy(isSaving = false) }
                _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "保存失败"))
            }
        }
    }

    fun toggleMuteAll(value: Boolean) {
        val state = _uiState.value
        if (!state.canManage || state.isSavingMuteAll) return
        _uiState.update { it.copy(isMuteAll = value, isSavingMuteAll = true) }
        viewModelScope.launch {
            groupRepository.setGroupGagAll(token, groupId, value)
                .onSuccess {
                    _uiState.update { it.copy(isSavingMuteAll = false) }
                    _events.emit(
                        GroupSettingsEvent.ShowToast(if (value) "已开启全员禁言" else "已关闭全员禁言")
                    )
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(isMuteAll = state.isMuteAll, isSavingMuteAll = false)
                    }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun setAutoDeleteTimer(seconds: Long) {
        val state = _uiState.value
        if (!state.isOwner || state.isSavingAutoDelete || state.autoDeleteMessageSeconds == seconds) return
        _uiState.update { it.copy(autoDeleteMessageSeconds = seconds, isSavingAutoDelete = true) }
        viewModelScope.launch {
            groupRepository.setAutoDeleteMessage(token, groupId, seconds)
                .onSuccess {
                    _uiState.update { it.copy(isSavingAutoDelete = false) }
                    _events.emit(GroupSettingsEvent.ShowToast("消息自动销毁设置已保存"))
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            autoDeleteMessageSeconds = state.autoDeleteMessageSeconds,
                            isSavingAutoDelete = false
                        )
                    }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun toggleRecommendation(value: Boolean) {
        val state = _uiState.value
        if (!state.isOwner || state.isSavingRecommendation) return
        _uiState.update { it.copy(recommendation = value, isSavingRecommendation = true) }
        viewModelScope.launch {
            groupRepository.setGroupRecommendation(token, groupId, value)
                .onSuccess {
                    _uiState.update { it.copy(isSavingRecommendation = false) }
                    _events.emit(
                        GroupSettingsEvent.ShowToast(if (value) "已加入群推荐" else "已取消群推荐")
                    )
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(recommendation = state.recommendation, isSavingRecommendation = false)
                    }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "设置失败"))
                }
        }
    }

    fun openTransferOwnerSheet() {
        val state = _uiState.value
        if (!state.isOwner || state.isTransferringOwner) return
        _uiState.update {
            it.copy(
                showTransferSheet = true,
                transferKeyword = "",
                isLoadingTransferMembers = true
            )
        }
        loadTransferMembers("")
    }

    fun closeTransferOwnerSheet() {
        if (_uiState.value.isTransferringOwner) return
        transferSearchJob?.cancel()
        _uiState.update {
            it.copy(showTransferSheet = false, transferTarget = null, transferKeyword = "")
        }
    }

    fun searchTransferMembers(keyword: String) {
        _uiState.update { it.copy(transferKeyword = keyword) }
        transferSearchJob?.cancel()
        transferSearchJob = viewModelScope.launch {
            delay(280)
            loadTransferMembers(keyword)
        }
    }

    private fun loadTransferMembers(keyword: String) {
        _uiState.update { it.copy(isLoadingTransferMembers = true) }
        viewModelScope.launch {
            memberRepository.listMembers(
                token = token,
                groupId = groupId,
                page = 1,
                size = 100,
                keywords = keyword.trim()
            ).onSuccess { list ->
                val candidates = list.filter { it.permissionLevel != 100 }
                _uiState.update {
                    it.copy(isLoadingTransferMembers = false, transferMembers = candidates)
                }
            }.onFailure { e ->
                _uiState.update { it.copy(isLoadingTransferMembers = false) }
                _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "加载成员失败"))
            }
        }
    }

    fun requestTransferTo(member: GroupMember) {
        if (!_uiState.value.isOwner || _uiState.value.isTransferringOwner) return
        _uiState.update { it.copy(transferTarget = member) }
    }

    fun cancelTransferConfirm() {
        if (_uiState.value.isTransferringOwner) return
        _uiState.update { it.copy(transferTarget = null) }
    }

    fun confirmTransferOwner() {
        val target = _uiState.value.transferTarget ?: return
        if (!_uiState.value.isOwner || _uiState.value.isTransferringOwner) return
        _uiState.update { it.copy(isTransferringOwner = true) }
        viewModelScope.launch {
            groupRepository.transferGroupOwner(token, groupId, target.userId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isTransferringOwner = false,
                            showTransferSheet = false,
                            transferTarget = null,
                            permissionLevel = 0
                        )
                    }
                    _events.emit(GroupSettingsEvent.ShowToast("已将群主转让给 ${target.name}"))
                    loadDetail()
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isTransferringOwner = false) }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "转让群主失败"))
                }
        }
    }

    fun requestDismissGroup() {
        if (!_uiState.value.isOwner || _uiState.value.isDismissingGroup) return
        _uiState.update { it.copy(showDismissConfirm = true) }
    }

    fun cancelDismissGroup() {
        if (_uiState.value.isDismissingGroup) return
        _uiState.update { it.copy(showDismissConfirm = false) }
    }

    fun confirmDismissGroup() {
        if (!_uiState.value.isOwner || _uiState.value.isDismissingGroup) return
        _uiState.update { it.copy(isDismissingGroup = true) }
        viewModelScope.launch {
            groupRepository.dismissGroup(token, groupId)
                .onSuccess {
                    LocalCache.currentAccountId()?.let { accountId ->
                        LocalCache.removeConversation(accountId, groupId, 2)
                    }
                    _uiState.update {
                        it.copy(isDismissingGroup = false, showDismissConfirm = false)
                    }
                    _events.emit(GroupSettingsEvent.ShowToast("群聊已解散"))
                    _events.emit(GroupSettingsEvent.GroupDismissed)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isDismissingGroup = false) }
                    _events.emit(GroupSettingsEvent.ShowToast(e.message ?: "解散群聊失败"))
                }
        }
    }
}