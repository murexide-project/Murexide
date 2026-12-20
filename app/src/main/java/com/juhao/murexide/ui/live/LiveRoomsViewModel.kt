package com.juhao.murexide.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.LiveRoomItem
import com.juhao.murexide.data.resolveLiveMessageInfo
import com.juhao.murexide.repository.LiveRepository
import com.juhao.murexide.repository.MessageRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LiveRoomsUiState(
    val rooms: List<LiveRoomItem> = emptyList(),
    val isLoading: Boolean = false,
    val creating: Boolean = false,
    val joiningRoomId: String? = null,
    val error: String? = null
)

data class LiveRoomLaunchPayload(
    val roomId: String,
    val chatId: String,
    val roomTitle: String,
    val joinToken: String,
    val roomAvatarUrl: String = "",
    val hostNickname: String = "",
    val roomOwnerId: String = "",
    val userToken: String,
    val currentUserId: String
)

class LiveRoomsViewModel(
    private val token: String,
    private val groupId: String,
    private val currentUserId: String,
    private val repository: LiveRepository = LiveRepository(),
    private val messageRepository: MessageRepository = MessageRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveRoomsUiState())
    val uiState: StateFlow<LiveRoomsUiState> = _uiState.asStateFlow()

    private val _launchEvents = MutableSharedFlow<LiveRoomLaunchPayload>(extraBufferCapacity = 1)
    val launchEvents: SharedFlow<LiveRoomLaunchPayload> = _launchEvents.asSharedFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    fun refresh(silent: Boolean = false) {
        if (groupId.isBlank()) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            }
            repository.getGroupLiveRooms(token, groupId)
                .onSuccess { rooms ->
                    _uiState.value = _uiState.value.copy(
                        rooms = rooms,
                        isLoading = false,
                        error = null
                    )
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = error.message ?: "获取语音房间失败"
                    )
                }
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    fun createRoom() {
        if (groupId.isBlank() || _uiState.value.creating) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(creating = true, error = null)
            val created = messageRepository.sendLiveRoomMessage(
                token = token,
                chatId = groupId,
                chatType = 2,
                title = "语音通话"
            )
            if (created.isFailure) {
                _uiState.value = _uiState.value.copy(
                    creating = false,
                    error = created.exceptionOrNull()?.message ?: "创建房间失败"
                )
                return@launch
            }
            val (msgId, joinToken) = created.getOrThrow()
            val rooms = repository.getGroupLiveRooms(token, groupId).getOrDefault(emptyList())
            _uiState.value = _uiState.value.copy(
                rooms = rooms,
                creating = false,
                error = null
            )
            val room = rooms.firstOrNull { it.roomId == msgId }
                ?: rooms.firstOrNull {
                    it.chatId == groupId && it.createBy == currentUserId
                }
            if (room != null) {
                join(room)
            } else {
                joinRoomInternal(
                    roomId = msgId,
                    chatId = groupId,
                    fallbackTitle = "语音通话",
                    fallbackHostName = "",
                    fallbackHostAvatar = "",
                    fallbackHostId = currentUserId,
                    joinTokenFallback = joinToken,
                    reportToSheet = true
                )
            }
        }
    }

    fun join(room: LiveRoomItem) {
        if (_uiState.value.joiningRoomId != null) return
        joinRoomInternal(
            roomId = room.roomId,
            chatId = room.chatId,
            fallbackTitle = room.title,
            fallbackHostName = room.nickname,
            fallbackHostAvatar = room.avatarUrl,
            fallbackHostId = room.userId.ifBlank { room.createBy },
            reportToSheet = true
        )
    }

    fun joinLiveMessage(message: MessageItem) {
        val info = message.resolveLiveMessageInfo() ?: return
        if (_uiState.value.joiningRoomId != null) return
        joinRoomInternal(
            roomId = info.roomId,
            chatId = message.chatId.ifBlank { groupId },
            fallbackTitle = info.title,
            fallbackHostName = message.senderName,
            fallbackHostAvatar = message.senderAvatar,
            fallbackHostId = message.senderId,
            joinTokenFallback = info.joinToken,
            reportToSheet = false
        )
    }

    private fun joinRoomInternal(
        roomId: String,
        chatId: String,
        fallbackTitle: String,
        fallbackHostName: String,
        fallbackHostAvatar: String,
        fallbackHostId: String,
        joinTokenFallback: String = "",
        reportToSheet: Boolean
    ) {
        if (roomId.isBlank()) {
            failJoin("房间 ID 为空", reportToSheet)
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                joiningRoomId = roomId,
                error = if (reportToSheet) null else _uiState.value.error
            )
            val joinResult = repository.joinLiveRoom(token, roomId, chatId)
            val joinToken = joinResult.getOrNull()?.takeIf { it.isNotBlank() }
                ?: joinTokenFallback.takeIf { it.isNotBlank() }
            if (joinToken == null) {
                failJoin(joinResult.exceptionOrNull()?.message ?: "加入语音房间失败", reportToSheet)
                return@launch
            }
            val infoResult = repository.getLiveRoomInfo(token, roomId)
            if (infoResult.isFailure) {
                repository.hangUpLiveRoom(token, roomId)
                failJoin(infoResult.exceptionOrNull()?.message ?: "获取语音房间详情失败", reportToSheet)
                return@launch
            }
            val roomInfo = infoResult.getOrThrow()
            var hostName = fallbackHostName
            var hostAvatar = fallbackHostAvatar
            if (hostName.isBlank() || hostAvatar.isBlank()) {
                val hostId = roomInfo.userId.ifBlank { roomInfo.createBy }.ifBlank { fallbackHostId }
                if (hostId.isNotBlank()) {
                    val profile = repository.getUserProfile(token, hostId).getOrNull()
                    if (profile != null) {
                        if (hostName.isBlank()) hostName = profile.name
                        if (hostAvatar.isBlank()) hostAvatar = profile.avatarUrl
                    }
                }
            }
            _launchEvents.tryEmit(
                LiveRoomLaunchPayload(
                    roomId = roomId,
                    chatId = chatId,
                    roomTitle = roomInfo.title.ifBlank { fallbackTitle.ifBlank { "语音房间" } },
                    joinToken = joinToken,
                    roomAvatarUrl = hostAvatar,
                    hostNickname = hostName,
                    roomOwnerId = roomInfo.userId.ifBlank { roomInfo.createBy },
                    userToken = token,
                    currentUserId = currentUserId
                )
            )
            _uiState.value = _uiState.value.copy(joiningRoomId = null)
        }
    }

    private fun failJoin(message: String, reportToSheet: Boolean) {
        _uiState.value = _uiState.value.copy(
            joiningRoomId = null,
            error = if (reportToSheet) message else _uiState.value.error
        )
        if (!reportToSheet) {
            _toastEvents.tryEmit(message)
        }
    }
}
