package com.juhao.murexide.ui.conversationdetail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.BotMenuItem
import com.juhao.murexide.data.InstructionItem
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.repository.BotRepository
import com.juhao.murexide.repository.InstructionRepository
import com.juhao.murexide.repository.ManagedBot
import com.juhao.murexide.utils.QiniuUploader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

data class BotSettingsUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val original: ManagedBot? = null,
    val name: String = "",
    val introduction: String = "",
    val avatarUrl: String = "",
    val isPrivate: Boolean = false,
    val isStop: Boolean = false,
    val isSavingStop: Boolean = false,
    val alwaysAgree: Boolean = false,
    val isSavingAlwaysAgree: Boolean = false,
    val groupLimit: Boolean = false,
    val isSavingGroupLimit: Boolean = false,
    val link: String = "",
    val subscribeType: Int = 0,
    val settingJson: String = "",
    val botToken: String = "",
    val tokenVisible: Boolean = false,
    val isUploadingAvatar: Boolean = false,
    val uploadProgress: Float = 0f,
    val isSaving: Boolean = false,
    val isResettingToken: Boolean = false,
    val showResetConfirm: Boolean = false,
    val showDeleteConfirm: Boolean = false,
    val isDeletingBot: Boolean = false,
    // 指令管理
    val showInstructionSheet: Boolean = false,
    val instructions: List<InstructionItem> = emptyList(),
    val isLoadingInstructions: Boolean = false,
    val isSubmittingInstruction: Boolean = false,
    val instructionSortDirty: Boolean = false,
    // 快捷菜单管理
    val showMenuSheet: Boolean = false,
    val menus: List<BotMenuItem> = emptyList(),
    val isLoadingMenus: Boolean = false,
    val isSubmittingMenu: Boolean = false
) {
    val infoChanged: Boolean
        get() = original != null && (
            name.trim() != original.nickname ||
                introduction.trim() != original.introduction ||
                avatarUrl.trim() != original.avatarUrl ||
                isPrivate != original.isPrivate
            )
    val linkChanged: Boolean
        get() = original != null &&
            (link.trim() != original.link || subscribeType != original.subscribeType)
    val settingChanged: Boolean
        get() = original != null && settingJson.trim() != original.settingJson.trim()
    val hasChanges: Boolean get() = infoChanged || linkChanged || settingChanged
}

class BotSettingsViewModel(
    private val token: String,
    private val botId: String,
    fallbackName: String = "",
    fallbackAvatar: String = "",
    private val repository: BotRepository = BotRepository(),
    private val instructionRepository: InstructionRepository = InstructionRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BotSettingsUiState(name = fallbackName, avatarUrl = fallbackAvatar)
    )
    val uiState: StateFlow<BotSettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<BotSettingsEvent>()
    val events: SharedFlow<BotSettingsEvent> = _events.asSharedFlow()

    sealed class BotSettingsEvent {
        data class ShowToast(val message: String) : BotSettingsEvent()
        object Saved : BotSettingsEvent()
        object BotDeleted : BotSettingsEvent()
    }

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            repository.getMyBot(token, botId)
                .onSuccess { bot ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            original = bot,
                            name = bot.nickname,
                            introduction = bot.introduction,
                            avatarUrl = bot.avatarUrl,
                            isPrivate = bot.isPrivate,
                            isStop = bot.isStop,
                            alwaysAgree = bot.alwaysAgree,
                            groupLimit = bot.groupLimit,
                            link = bot.link,
                            subscribeType = bot.subscribeType,
                            settingJson = bot.settingJson,
                            botToken = bot.token
                        )
                    }
                    refreshInstructionAndMenuSummary(bot.nickname)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoading = false, loadError = e.message ?: "加载机器人信息失败") }
                }
        }
    }

    private fun refreshInstructionAndMenuSummary(botName: String) {
        viewModelScope.launch {
            instructionRepository.getBotInstructions(token, botId, botName)
                .onSuccess { list -> _uiState.update { it.copy(instructions = list) } }
        }
        viewModelScope.launch {
            instructionRepository.getBotMenus(token, botId)
                .onSuccess { list -> _uiState.update { it.copy(menus = list) } }
        }
    }

    fun updateName(value: String) = _uiState.update { it.copy(name = value) }
    fun updateIntroduction(value: String) = _uiState.update { it.copy(introduction = value) }
    fun togglePrivate(value: Boolean) = _uiState.update { it.copy(isPrivate = value) }
    fun updateLink(value: String) = _uiState.update { it.copy(link = value) }
    fun updateSubscribeType(value: Int) = _uiState.update { it.copy(subscribeType = value) }
    fun updateSettingJson(value: String) = _uiState.update { it.copy(settingJson = value) }
    fun toggleTokenVisible() = _uiState.update { it.copy(tokenVisible = !it.tokenVisible) }
    fun showResetConfirm(show: Boolean) = _uiState.update { it.copy(showResetConfirm = show) }
    fun showDeleteConfirm(show: Boolean) {
        if (_uiState.value.isDeletingBot) return
        _uiState.update { it.copy(showDeleteConfirm = show) }
    }

    /** 启用/停用机器人开关（enabled = true 表示运行中，即 isStop = false）。 */
    fun toggleBotEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (state.isSavingStop) return
        val targetStop = !enabled
        _uiState.update { it.copy(isStop = targetStop, isSavingStop = true) }
        viewModelScope.launch {
            repository.setBotStop(token, botId, stop = targetStop)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSavingStop = false,
                            original = it.original?.copy(isStop = targetStop)
                        )
                    }
                    _events.emit(
                        BotSettingsEvent.ShowToast(if (enabled) "机器人已启用" else "机器人已停用")
                    )
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isStop = state.isStop, isSavingStop = false) }
                    _events.emit(BotSettingsEvent.ShowToast(e.message ?: "切换机器人状态失败"))
                }
        }
    }

    fun toggleAlwaysAgree(value: Boolean) {
        val state = _uiState.value
        val original = state.original ?: return
        if (state.isSavingAlwaysAgree) return
        _uiState.update { it.copy(alwaysAgree = value, isSavingAlwaysAgree = true) }
        viewModelScope.launch {
            val res = repository.setAlwaysAgree(token, botId, value).fold(
                onSuccess = { Result.success(Unit) },
                onFailure = {
                    repository.editBot(
                        token = token,
                        botId = botId,
                        nickname = state.name.trim().ifBlank { original.nickname },
                        introduction = state.introduction.trim(),
                        avatarUrl = state.avatarUrl.trim(),
                        isPrivate = state.isPrivate,
                        alwaysAgree = value,
                        groupLimit = state.groupLimit
                    )
                }
            )
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isSavingAlwaysAgree = false,
                        original = it.original?.copy(alwaysAgree = value)
                    )
                }
                _events.emit(
                    BotSettingsEvent.ShowToast(if (value) "已开启自动同意进群" else "已关闭自动同意进群")
                )
            }.onFailure { e ->
                _uiState.update {
                    it.copy(alwaysAgree = state.alwaysAgree, isSavingAlwaysAgree = false)
                }
                _events.emit(BotSettingsEvent.ShowToast(e.message ?: "设置失败"))
            }
        }
    }

    fun toggleGroupLimit(value: Boolean) {
        val state = _uiState.value
        val original = state.original ?: return
        if (state.isSavingGroupLimit) return
        _uiState.update { it.copy(groupLimit = value, isSavingGroupLimit = true) }
        viewModelScope.launch {
            val res = repository.setGroupLimit(token, botId, value).fold(
                onSuccess = { Result.success(Unit) },
                onFailure = {
                    repository.editBot(
                        token = token,
                        botId = botId,
                        nickname = state.name.trim().ifBlank { original.nickname },
                        introduction = state.introduction.trim(),
                        avatarUrl = state.avatarUrl.trim(),
                        isPrivate = state.isPrivate,
                        alwaysAgree = state.alwaysAgree,
                        groupLimit = value
                    )
                }
            )
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isSavingGroupLimit = false,
                        original = it.original?.copy(groupLimit = value)
                    )
                }
                _events.emit(
                    BotSettingsEvent.ShowToast(if (value) "已开启限制进群" else "已关闭限制进群")
                )
            }.onFailure { e ->
                _uiState.update {
                    it.copy(groupLimit = state.groupLimit, isSavingGroupLimit = false)
                }
                _events.emit(BotSettingsEvent.ShowToast(e.message ?: "设置失败"))
            }
        }
    }

    fun confirmDeleteBot() {
        if (_uiState.value.isDeletingBot) return
        _uiState.update { it.copy(isDeletingBot = true) }
        viewModelScope.launch {
            repository.deleteBot(token, botId)
                .onSuccess {
                    LocalCache.currentAccountId()?.let { accountId ->
                        LocalCache.removeConversation(accountId, botId, 3)
                    }
                    _uiState.update { it.copy(isDeletingBot = false, showDeleteConfirm = false) }
                    _events.emit(BotSettingsEvent.ShowToast("机器人已删除"))
                    _events.emit(BotSettingsEvent.BotDeleted)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isDeletingBot = false) }
                    _events.emit(BotSettingsEvent.ShowToast("删除失败: ${e.message}"))
                }
        }
    }

    // ---------- 指令管理面板 ----------

    fun openInstructionSheet() {
        _uiState.update { it.copy(showInstructionSheet = true, isLoadingInstructions = true) }
        loadInstructions()
    }

    fun closeInstructionSheet() {
        _uiState.update { it.copy(showInstructionSheet = false) }
    }

    private fun loadInstructions() {
        viewModelScope.launch {
            val botName = _uiState.value.name
            instructionRepository.getBotInstructions(token, botId, botName)
                .onSuccess { list ->
                    _uiState.update {
                        it.copy(
                            instructions = list,
                            isLoadingInstructions = false,
                            instructionSortDirty = false
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoadingInstructions = false) }
                    _events.emit(BotSettingsEvent.ShowToast(e.message ?: "获取指令列表失败"))
                }
        }
    }

    fun moveInstruction(fromIndex: Int, toIndex: Int) {
        val current = _uiState.value.instructions.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        _uiState.update { it.copy(instructions = current, instructionSortDirty = true) }
    }

    fun saveInstructionSort() {
        val state = _uiState.value
        if (state.isSubmittingInstruction || !state.instructionSortDirty) return
        _uiState.update { it.copy(isSubmittingInstruction = true) }
        viewModelScope.launch {
            instructionRepository.sortInstructions(
                token = token,
                botId = botId,
                orderedIds = state.instructions.map { it.id }
            ).onSuccess {
                _uiState.update {
                    it.copy(isSubmittingInstruction = false, instructionSortDirty = false)
                }
                _events.emit(BotSettingsEvent.ShowToast("指令排序已保存"))
            }.onFailure { e ->
                _uiState.update { it.copy(isSubmittingInstruction = false) }
                _events.emit(BotSettingsEvent.ShowToast("排序保存失败: ${e.message}"))
            }
        }
    }

    fun saveInstruction(
        editingId: Long?,
        name: String,
        desc: String,
        type: Int,
        hintText: String,
        defaultText: String,
        formJson: String
    ) {
        if (_uiState.value.isSubmittingInstruction) return
        _uiState.update { it.copy(isSubmittingInstruction = true) }
        viewModelScope.launch {
            val result = if (editingId == null) {
                instructionRepository.createInstruction(
                    token = token,
                    botId = botId,
                    name = name,
                    desc = desc,
                    type = type,
                    hintText = hintText,
                    defaultText = defaultText,
                    formJson = formJson
                )
            } else {
                instructionRepository.editInstruction(
                    token = token,
                    id = editingId,
                    botId = botId,
                    name = name,
                    desc = desc,
                    type = type,
                    hintText = hintText,
                    defaultText = defaultText,
                    formJson = formJson
                )
            }
            result.onSuccess {
                _uiState.update { it.copy(isSubmittingInstruction = false) }
                _events.emit(
                    BotSettingsEvent.ShowToast(if (editingId == null) "指令已创建" else "指令已更新")
                )
                loadInstructions()
            }.onFailure { e ->
                _uiState.update { it.copy(isSubmittingInstruction = false) }
                _events.emit(BotSettingsEvent.ShowToast(e.message ?: "保存指令失败"))
            }
        }
    }

    fun deleteInstruction(item: InstructionItem) {
        if (_uiState.value.isSubmittingInstruction) return
        _uiState.update { it.copy(isSubmittingInstruction = true) }
        viewModelScope.launch {
            instructionRepository.deleteInstruction(token, item.id, botId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingInstruction = false,
                            instructions = state.instructions.filterNot { it.id == item.id }
                        )
                    }
                    _events.emit(BotSettingsEvent.ShowToast("指令已删除"))
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isSubmittingInstruction = false) }
                    _events.emit(BotSettingsEvent.ShowToast("删除失败: ${e.message}"))
                }
        }
    }

    // ---------- 底部快捷菜单管理面板 ----------

    fun openMenuSheet() {
        _uiState.update { it.copy(showMenuSheet = true, isLoadingMenus = true) }
        loadMenus()
    }

    fun closeMenuSheet() {
        _uiState.update { it.copy(showMenuSheet = false) }
    }

    private fun loadMenus() {
        viewModelScope.launch {
            instructionRepository.getBotMenus(token, botId)
                .onSuccess { list ->
                    _uiState.update { it.copy(menus = list, isLoadingMenus = false) }
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isLoadingMenus = false) }
                    _events.emit(BotSettingsEvent.ShowToast(e.message ?: "获取快捷菜单失败"))
                }
        }
    }

    fun saveMenu(
        editingId: Long?,
        name: String,
        content: String,
        menuType: Int,
        menuAction: Int
    ) {
        if (_uiState.value.isSubmittingMenu) return
        _uiState.update { it.copy(isSubmittingMenu = true) }
        viewModelScope.launch {
            val result = if (editingId == null || editingId == 0L) {
                instructionRepository.createBotMenu(
                    token = token,
                    botId = botId,
                    name = name,
                    content = content,
                    menuType = menuType,
                    menuAction = menuAction
                )
            } else {
                instructionRepository.editBotMenu(
                    token = token,
                    id = editingId,
                    botId = botId,
                    name = name,
                    content = content,
                    menuType = menuType,
                    menuAction = menuAction
                )
            }
            result.onSuccess {
                _uiState.update { it.copy(isSubmittingMenu = false) }
                _events.emit(
                    BotSettingsEvent.ShowToast(if (editingId == null) "快捷菜单已创建" else "快捷菜单已更新")
                )
                loadMenus()
            }.onFailure { e ->
                _uiState.update { it.copy(isSubmittingMenu = false) }
                _events.emit(BotSettingsEvent.ShowToast(e.message ?: "保存快捷菜单失败"))
            }
        }
    }

    fun deleteMenu(item: BotMenuItem) {
        if (_uiState.value.isSubmittingMenu) return
        _uiState.update { it.copy(isSubmittingMenu = true) }
        viewModelScope.launch {
            instructionRepository.deleteBotMenu(token, item.id, botId)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            isSubmittingMenu = false,
                            menus = state.menus.filterNot { it.id == item.id }
                        )
                    }
                    _events.emit(BotSettingsEvent.ShowToast("快捷菜单已删除"))
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isSubmittingMenu = false) }
                    _events.emit(BotSettingsEvent.ShowToast("删除失败: ${e.message}"))
                }
        }
    }

    fun uploadAvatar(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingAvatar = true, uploadProgress = 0f) }
            val uploader = QiniuUploader(context = context, userToken = token)
            uploader.uploadFromUri(
                context = context,
                uri = uri,
                onProgress = { percent -> _uiState.update { it.copy(uploadProgress = percent) } }
            ).onSuccess { response ->
                val avatarUrl = "https://chat-img.jwznb.com/${response.key}"
                _uiState.update { it.copy(isUploadingAvatar = false, avatarUrl = avatarUrl) }
                _events.emit(BotSettingsEvent.ShowToast("头像已上传，保存后生效"))
            }.onFailure { e ->
                _uiState.update { it.copy(isUploadingAvatar = false) }
                _events.emit(BotSettingsEvent.ShowToast("头像上传失败: ${e.message}"))
            }
        }
    }

    /** 只提交有改动的部分，每部分对应一个接口。 */
    fun save() {
        val state = _uiState.value
        val original = state.original ?: return
        if (state.isSaving || state.isUploadingAvatar) return
        if (!state.hasChanges) {
            viewModelScope.launch { _events.emit(BotSettingsEvent.ShowToast("没有需要保存的修改")) }
            return
        }
        validate(state)?.let { error ->
            viewModelScope.launch { _events.emit(BotSettingsEvent.ShowToast(error)) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val errors = mutableListOf<String>()
            var updated = original
            val name = state.name.trim()
            val introduction = state.introduction.trim()
            val avatarUrl = state.avatarUrl.trim()
            val link = state.link.trim()
            val settingJson = state.settingJson.trim()

            if (state.infoChanged) {
                repository.editBot(
                    token = token,
                    botId = botId,
                    nickname = name,
                    introduction = introduction,
                    avatarUrl = avatarUrl,
                    isPrivate = state.isPrivate,
                    alwaysAgree = state.alwaysAgree,
                    groupLimit = state.groupLimit
                )
                    .onSuccess {
                        updated = updated.copy(
                            nickname = name,
                            introduction = introduction,
                            avatarUrl = avatarUrl,
                            isPrivate = state.isPrivate
                        )
                    }
                    .onFailure { errors += "基本信息：${it.message}" }
            }
            if (state.linkChanged) {
                repository.editSubscribedLink(token, botId, link, state.subscribeType)
                    .onSuccess { updated = updated.copy(link = link, subscribeType = state.subscribeType) }
                    .onFailure { errors += "订阅地址：${it.message}" }
            }
            if (state.settingChanged) {
                repository.editSettingJson(token, botId, settingJson)
                    .onSuccess { updated = updated.copy(settingJson = settingJson) }
                    .onFailure { errors += "设置 JSON：${it.message}" }
            }

            _uiState.update { it.copy(isSaving = false, original = updated) }
            if (errors.isEmpty()) {
                _events.emit(BotSettingsEvent.ShowToast("机器人设置已保存"))
                _events.emit(BotSettingsEvent.Saved)
            } else {
                _events.emit(BotSettingsEvent.ShowToast(errors.joinToString("\n")))
            }
        }
    }

    fun resetToken() {
        if (_uiState.value.isResettingToken) return
        viewModelScope.launch {
            _uiState.update { it.copy(showResetConfirm = false, isResettingToken = true) }
            repository.resetToken(token, botId)
                .onSuccess { newToken ->
                    _uiState.update {
                        it.copy(
                            isResettingToken = false,
                            botToken = newToken,
                            tokenVisible = true,
                            original = it.original?.copy(token = newToken)
                        )
                    }
                    _events.emit(BotSettingsEvent.ShowToast("Token 已重置，旧 Token 已失效"))
                }
                .onFailure { e ->
                    _uiState.update { it.copy(isResettingToken = false) }
                    _events.emit(BotSettingsEvent.ShowToast("重置失败: ${e.message}"))
                }
        }
    }

    private fun validate(s: BotSettingsUiState): String? {
        if (s.name.isBlank()) return "机器人名称不能为空"
        val link = s.link.trim()
        if (link.isNotEmpty()) {
            val ok = if (s.subscribeType == 1) {
                link.startsWith("ws://") || link.startsWith("wss://")
            } else {
                link.startsWith("http://") || link.startsWith("https://")
            }
            if (!ok) {
                return if (s.subscribeType == 1) "WSS 订阅地址需以 ws:// 或 wss:// 开头"
                else "URL 订阅地址需以 http:// 或 https:// 开头"
            }
        }
        val setting = s.settingJson.trim()
        if (setting.isNotEmpty() && s.settingChanged) {
            val isArray = runCatching { Json.parseToJsonElement(setting) is JsonArray }.getOrDefault(false)
            if (!isArray) return "设置 JSON 必须是 JSON 数组，例如 []"
        }
        return null
    }
}
