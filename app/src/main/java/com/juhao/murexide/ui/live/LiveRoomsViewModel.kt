package com.juhao.murexide.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.LiveRoomItem
import com.juhao.murexide.repository.LiveRepository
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
    val userToken: String,
    val currentUserId: String
)

class LiveRoomsViewModel(
    private val token: String,
    private val groupId: String,
    private val currentUserId: String,
    private val repository: LiveRepository = LiveRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveRoomsUiState())
    val uiState: StateFlow<LiveRoomsUiState> = _uiState.asStateFlow()

    private val _launchEvents = MutableSharedFlow<LiveRoomLaunchPayload>(extraBufferCapacity = 1)
    val launchEvents: SharedFlow<LiveRoomLaunchPayload> = _launchEvents.asSharedFlow()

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

    fun join(room: LiveRoomItem) {
        if (_uiState.value.joiningRoomId != null) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(joiningRoomId = room.roomId, error = null)
            val joinResult = repository.joinLiveRoom(token, room.roomId, room.chatId)
            if (joinResult.isFailure) {
                _uiState.value = _uiState.value.copy(
                    joiningRoomId = null,
                    error = joinResult.exceptionOrNull()?.message ?: "加入语音房间失败"
                )
                return@launch
            }
            val infoResult = repository.getLiveRoomInfo(token, room.roomId)
            if (infoResult.isFailure) {
                _uiState.value = _uiState.value.copy(
                    joiningRoomId = null,
                    error = infoResult.exceptionOrNull()?.message ?: "获取语音房间详情失败"
                )
                repository.hangUpLiveRoom(token, room.roomId)
                return@launch
            }
            val roomInfo = infoResult.getOrThrow()
            var hostName = room.nickname
            var hostAvatar = room.avatarUrl
            if (hostName.isBlank() || hostAvatar.isBlank()) {
                val hostId = room.userId.ifBlank { room.createBy }.ifBlank { roomInfo.userId }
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
                    roomId = room.roomId,
                    chatId = room.chatId,
                    roomTitle = roomInfo.title.ifBlank { room.title.ifBlank { "语音房间" } },
                    joinToken = joinResult.getOrDefault(""),
                    roomAvatarUrl = hostAvatar,
                    hostNickname = hostName,
                    userToken = token,
                    currentUserId = currentUserId
                )
            )
            _uiState.value = _uiState.value.copy(joiningRoomId = null)
        }
    }
}
