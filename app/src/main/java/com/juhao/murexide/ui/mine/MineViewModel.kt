package com.juhao.murexide.ui.mine

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.repository.AuthRepository
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.repository.FriendRepository
import com.juhao.murexide.repository.UserInfo
import com.juhao.murexide.data.BlacklistedUserItem
import com.juhao.murexide.data.CoinRecordItem
import com.juhao.murexide.data.SaveUserDataRequest
import com.juhao.murexide.data.UserMedal
import com.juhao.murexide.data.UserMedalDetail
import com.juhao.murexide.data.UserProfileData
import com.juhao.murexide.utils.QiniuUploader
import android.content.Context
import android.net.Uri
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.data.local.LocalCache
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

sealed class MineUiState {
    object Loading : MineUiState()
    data class Success(
        val userInfo: UserInfo,
        val onlineDay: Int? = null,
        val continuousOnlineDay: Int? = null,
        val introduction: String = "",
        val medals: List<UserMedal> = emptyList(),
        val userProfile: UserProfileData? = null,
        val isUploadingAvatar: Boolean = false,
        val uploadProgress: Float = 0f,
        val isSavingProfile: Boolean = false
    ) : MineUiState()
    data class Error(val message: String) : MineUiState()
}

data class CoinRecordsSheetState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val records: List<CoinRecordItem> = emptyList(),
    val error: String? = null
)

data class MedalSheetState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val medals: List<UserMedalDetail> = emptyList(),
    val error: String? = null
)

data class BlacklistSheetState(
    val isVisible: Boolean = false,
    val isLoading: Boolean = false,
    val unblockingUserId: String? = null,
    val users: List<BlacklistedUserItem> = emptyList(),
    val error: String? = null
)

class MineViewModel(
    application: Application,
    private val token: String,
    private val repository: AuthRepository = AuthRepository(),
    private val detailRepository: ConversationDetailRepository = ConversationDetailRepository(),
    private val friendRepository: FriendRepository = FriendRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow<MineUiState>(MineUiState.Loading)
    val uiState: StateFlow<MineUiState> = _uiState

    private val _eventFlow = MutableSharedFlow<MineEvent>()
    val eventFlow: SharedFlow<MineEvent> = _eventFlow

    private val _inviteCodeState = MutableStateFlow(InviteCodeEditState())
    val inviteCodeState: StateFlow<InviteCodeEditState> = _inviteCodeState

    private val _coinRecordsState = MutableStateFlow(CoinRecordsSheetState())
    val coinRecordsState: StateFlow<CoinRecordsSheetState> = _coinRecordsState.asStateFlow()

    private val _medalState = MutableStateFlow(MedalSheetState())
    val medalState: StateFlow<MedalSheetState> = _medalState.asStateFlow()

    private val _blacklistState = MutableStateFlow(BlacklistSheetState())
    val blacklistState: StateFlow<BlacklistSheetState> = _blacklistState.asStateFlow()

    private val accountStorage = AccountStorage.getInstance(application)
    private val cacheJson = Json { ignoreUnknownKeys = true }

    sealed class MineEvent {
        data class ShowToast(val message: String) : MineEvent()
        object ProfileUpdated : MineEvent()
    }

    data class InviteCodeEditState(
        val isVisible: Boolean = false,
        val code: String = "",
        val isLoading: Boolean = false,
        val error: String? = null
    )

    init {
        loadCachedUserInfo()
        loadUserInfo()
    }

    fun loadUserInfo() {
        viewModelScope.launch {
            if (_uiState.value !is MineUiState.Success) {
                _uiState.value = MineUiState.Loading
            }

            repository.getUserInfo(token).onSuccess { userInfo ->
                _uiState.value = MineUiState.Success(userInfo)

                detailRepository.getDetail(token, userInfo.id, 1).onSuccess { detail ->
                    val current = _uiState.value
                    accountStorage.validateAccount(
                        UserAccount(
                            username = detail.name,
                            avatar = detail.avatarUrl,
                            id = detail.chatId
                        )
                    )
                    if (current is MineUiState.Success) {
                        _uiState.value = current.copy(
                            onlineDay = detail.onlineDay,
                            continuousOnlineDay = detail.continuousOnlineDay,
                            introduction = detail.introduction,
                            medals = detail.medals
                        )
                    }
                }

                repository.getUserData(token).onSuccess { profile ->
                    val current = _uiState.value
                    if (current is MineUiState.Success) {
                        _uiState.value = current.copy(userProfile = profile)
                    }
                }
            }.onFailure { error ->
                _uiState.value = MineUiState.Error(error.message ?: "获取用户信息失败")
            }
        }
    }

    /** 上传并修改头像 */
    fun uploadAndChangeAvatar(context: Context, uri: Uri) {
        viewModelScope.launch {
            val currentState = _uiState.value
            if (currentState is MineUiState.Success) {
                _uiState.value = currentState.copy(isUploadingAvatar = true, uploadProgress = 0f)
            }

            val uploader = QiniuUploader(
                context = context,
                userToken = token
            )
            
            uploader.uploadFromUri(
                context = context, 
                uri = uri,
                onProgress = { percent ->
                    val state = _uiState.value
                    if (state is MineUiState.Success) {
                        _uiState.value = state.copy(uploadProgress = percent)
                    }
                }
            ).onSuccess { response ->
                val avatarUrl = "https://chat-img.jwznb.com/${response.key}"
                repository.editAvatar(token, avatarUrl).onSuccess {
                    _eventFlow.emit(MineEvent.ShowToast("头像修改成功"))
                    loadUserInfo()
                }.onFailure { error ->
                    _eventFlow.emit(MineEvent.ShowToast(error.message ?: "修改头像失败"))
                    val state = _uiState.value
                    if (state is MineUiState.Success) {
                        _uiState.value = state.copy(isUploadingAvatar = false)
                    }
                }
            }.onFailure { error ->
                _eventFlow.emit(MineEvent.ShowToast("上传失败: ${error.message}"))
                val state = _uiState.value
                if (state is MineUiState.Success) {
                    _uiState.value = state.copy(isUploadingAvatar = false)
                }
            }
        }
    }

    /** 按 API 约束依次保存昵称和个人资料。 */
    fun saveProfile(
        nickname: String,
        introduction: String,
        gender: Int,
        birthday: Long,
        province: String,
        city: String,
        district: String,
        locationCode: String
    ) {
        val normalizedNickname = nickname.trim()
        val normalizedProvince = province.trim()
        val normalizedCity = city.trim()
        val normalizedDistrict = district.trim()
        val normalizedLocationCode = locationCode.trim()
        val validationError = validateProfile(
            nickname = normalizedNickname,
            gender = gender,
            birthday = birthday,
            province = normalizedProvince,
            city = normalizedCity,
            district = normalizedDistrict,
            locationCode = normalizedLocationCode
        )

        if (validationError != null) {
            viewModelScope.launch {
                _eventFlow.emit(MineEvent.ShowToast(validationError))
            }
            return
        }

        viewModelScope.launch {
            val current = _uiState.value as? MineUiState.Success ?: return@launch
            if (current.isSavingProfile) return@launch
            _uiState.value = current.copy(isSavingProfile = true)

            if (normalizedNickname != current.userInfo.name) {
                val nicknameResult = repository.editNickname(token, normalizedNickname)
                val nicknameError = nicknameResult.exceptionOrNull()
                if (nicknameError != null) {
                    setProfileSaving(false)
                    _eventFlow.emit(
                        MineEvent.ShowToast(nicknameError.message ?: "昵称保存失败")
                    )
                    return@launch
                }

                val savingState = _uiState.value
                if (savingState is MineUiState.Success) {
                    _uiState.value = savingState.copy(
                        userInfo = savingState.userInfo.copy(name = normalizedNickname)
                    )
                }
            }

            val request = SaveUserDataRequest(
                introduction = introduction.trim(),
                gender = gender,
                birthday = birthday,
                province = normalizedProvince,
                city = normalizedCity,
                district = normalizedDistrict,
                locationCode = normalizedLocationCode
            )

            repository.saveUserData(token, request).onSuccess {
                setProfileSaving(false)
                _eventFlow.emit(MineEvent.ShowToast("个人资料修改成功"))
                _eventFlow.emit(MineEvent.ProfileUpdated)
            }.onFailure { error ->
                setProfileSaving(false)
                _eventFlow.emit(MineEvent.ShowToast(error.message ?: "修改个人资料失败"))
            }
        }
    }

    fun openInviteCodeEditor() {
        val state = _uiState.value as? MineUiState.Success ?: return
        _inviteCodeState.value = InviteCodeEditState(
            isVisible = true,
            code = state.userInfo.invitationCode
        )
    }

    fun updateInviteCode(code: String) {
        val current = _inviteCodeState.value
        if (current.isLoading) return
        _inviteCodeState.value = current.copy(code = code, error = null)
    }

    fun dismissInviteCodeEditor() {
        if (_inviteCodeState.value.isLoading) return
        _inviteCodeState.value = InviteCodeEditState()
    }

    fun confirmInviteCode() {
        val current = _inviteCodeState.value
        if (current.isLoading) return
        val code = current.code.trim()
        if (code.isEmpty()) {
            _inviteCodeState.value = current.copy(error = "邀请码不能为空")
            return
        }
        val state = _uiState.value as? MineUiState.Success ?: return
        if (code == state.userInfo.invitationCode) {
            _inviteCodeState.value = current.copy(error = "邀请码没有变化")
            return
        }

        _inviteCodeState.value = current.copy(code = code, isLoading = true, error = null)
        viewModelScope.launch {
            repository.changeInvitationCode(token, code).onSuccess {
                val latest = _uiState.value
                if (latest is MineUiState.Success) {
                    _uiState.value = latest.copy(
                        userInfo = latest.userInfo.copy(invitationCode = code)
                    )
                }
                _inviteCodeState.value = InviteCodeEditState()
                _eventFlow.emit(MineEvent.ShowToast("修改成功"))
                if (LocalCache.currentAccountId() == state.userInfo.id) {
                    repository.getUserInfo(token)
                }
            }.onFailure { error ->
                _inviteCodeState.value = _inviteCodeState.value.copy(
                    isLoading = false,
                    error = error.message ?: "修改邀请码失败"
                )
            }
        }
    }

    private fun loadCachedUserInfo() {
        viewModelScope.launch {
            val accountId = LocalCache.currentAccountId() ?: return@launch
            val info = LocalCache.getPayload(accountId, LocalCache.KIND_PROFILE, "info")
                ?.let { cached ->
                    runCatching { cacheJson.decodeFromString(UserInfo.serializer(), cached.payload) }.getOrNull()
                }
                ?: return@launch
            val profile = LocalCache.getPayload(accountId, LocalCache.KIND_PROFILE, "data")
                ?.let { cached ->
                    runCatching {
                        cacheJson.decodeFromString(UserProfileData.serializer(), cached.payload)
                    }.getOrNull()
                }
            _uiState.value = MineUiState.Success(userInfo = info, userProfile = profile)
        }
    }

    private fun setProfileSaving(isSaving: Boolean) {
        val current = _uiState.value
        if (current is MineUiState.Success) {
            _uiState.value = current.copy(isSavingProfile = isSaving)
        }
    }

    private fun validateProfile(
        nickname: String,
        gender: Int,
        birthday: Long,
        province: String,
        city: String,
        district: String,
        locationCode: String
    ): String? {
        if (nickname.isBlank()) return "昵称不能为空"
        
        if (birthday > 0L) {
            val currentTime = System.currentTimeMillis() / 1000L
            if (birthday > currentTime) return "生日不能晚于今天"
        }
        
        return null
    }

    fun openCoinRecords() {
        _coinRecordsState.value = CoinRecordsSheetState(isVisible = true, isLoading = true)
        loadCoinRecords()
    }

    fun loadCoinRecords() {
        _coinRecordsState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            repository.getCoinRecords(token).onSuccess { list ->
                _coinRecordsState.update { it.copy(isLoading = false, records = list, error = null) }
            }.onFailure { error ->
                _coinRecordsState.update {
                    it.copy(isLoading = false, error = error.message ?: "获取金币记录失败")
                }
            }
        }
    }

    fun dismissCoinRecords() {
        _coinRecordsState.value = CoinRecordsSheetState()
    }

    fun openMedalSheet() {
        _medalState.value = MedalSheetState(isVisible = true, isLoading = true)
        loadMedals()
    }

    fun loadMedals() {
        val fallback = (_uiState.value as? MineUiState.Success)?.medals.orEmpty()
        _medalState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            repository.getUserMedals(token, fallback).onSuccess { list ->
                _medalState.update { it.copy(isLoading = false, medals = list, error = null) }
            }.onFailure { error ->
                _medalState.update {
                    it.copy(isLoading = false, error = error.message ?: "获取勋章失败")
                }
            }
        }
    }

    fun saveMedalSort(wearingIds: List<Long>) {
        if (_medalState.value.isSaving) return
        _medalState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            repository.sortUserMedals(token, wearingIds).onSuccess {
                _medalState.value = MedalSheetState()
                _eventFlow.emit(MineEvent.ShowToast("勋章顺序已更新"))
                loadUserInfo()
            }.onFailure { error ->
                _medalState.update { it.copy(isSaving = false) }
                _eventFlow.emit(MineEvent.ShowToast(error.message ?: "保存勋章顺序失败"))
            }
        }
    }

    fun dismissMedalSheet() {
        if (_medalState.value.isSaving) return
        _medalState.value = MedalSheetState()
    }

    fun openBlacklistSheet() {
        _blacklistState.value = BlacklistSheetState(isVisible = true, isLoading = true)
        loadBlacklist()
    }

    fun loadBlacklist() {
        _blacklistState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            friendRepository.getBlacklist(token).onSuccess { users ->
                _blacklistState.update { it.copy(isLoading = false, users = users, error = null) }
            }.onFailure { error ->
                _blacklistState.update {
                    it.copy(isLoading = false, error = error.message ?: "获取黑名单失败")
                }
            }
        }
    }

    fun unblockFromSheet(user: BlacklistedUserItem) {
        if (_blacklistState.value.unblockingUserId != null) return
        _blacklistState.update { it.copy(unblockingUserId = user.userId) }
        viewModelScope.launch {
            friendRepository.unblockUser(token, user.userId).onSuccess {
                _blacklistState.update { state ->
                    state.copy(
                        unblockingUserId = null,
                        users = state.users.filterNot { it.userId == user.userId }
                    )
                }
                _eventFlow.emit(MineEvent.ShowToast("已将 ${user.name} 移出黑名单"))
            }.onFailure { error ->
                _blacklistState.update { it.copy(unblockingUserId = null) }
                _eventFlow.emit(MineEvent.ShowToast(error.message ?: "移出黑名单失败"))
            }
        }
    }

    fun dismissBlacklistSheet() {
        if (_blacklistState.value.unblockingUserId != null) return
        _blacklistState.value = BlacklistSheetState()
    }
}
