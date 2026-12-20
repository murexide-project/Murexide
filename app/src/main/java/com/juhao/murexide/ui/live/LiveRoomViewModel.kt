package com.juhao.murexide.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.repository.LiveRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class LiveRoomSessionConfig(
    val roomId: String = "",
    val chatId: String = "",
    val roomTitle: String = "",
    val joinToken: String = "",
    val roomAvatarUrl: String = "",
    val hostNickname: String = "",
    val roomOwnerId: String = "",
    val userToken: String = "",
    val currentUserId: String = "",
    val currentUserName: String = "",
    val currentUserAvatar: String = ""
)

data class LiveRoomUiState(
    val connected: Boolean = false,
    val connecting: Boolean = true,
    val closing: Boolean = false,
    val failed: Boolean = false,
    val reconnecting: Boolean = false,
    val micOn: Boolean = false,
    val camOn: Boolean = false,
    val screenOn: Boolean = false,
    val screenAudioMode: String = "none",
    val audioOn: Boolean = false,
    val audioOnly: Boolean = false,
    val audioMutedAll: Boolean = false,
    val micBusy: Boolean = false,
    val camBusy: Boolean = false,
    val screenBusy: Boolean = false,
    val paused: Boolean = false,
    val fullscreen: Boolean = false,
    val count: Int = 0,
    val joinedAt: Long = 0L,
    val error: String = "",
    val audioBlocked: Boolean = false
)

class LiveRoomViewModel(
    private val repository: LiveRepository = LiveRepository()
) : ViewModel() {
    private var hasLeftRoom = false

    fun leaveRoom(token: String, roomId: String, onComplete: () -> Unit) {
        if (hasLeftRoom) {
            onComplete()
            return
        }
        hasLeftRoom = true
        if (token.isBlank() || roomId.isBlank()) {
            onComplete()
            return
        }
        viewModelScope.launch {
            withTimeoutOrNull(8_000L) {
                runCatching { repository.hangUpLiveRoom(token, roomId) }
            }
            onComplete()
        }
    }
}
