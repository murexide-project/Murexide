package com.juhao.murexide.ui.conversationdetail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.DiskFileItem
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.repository.DiskRepository
import com.juhao.murexide.utils.QiniuUploader
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiskUiState(
    val isLoading: Boolean = false,
    val files: List<DiskFileItem> = emptyList(),
    val totalSize: Long = 0,
    val currentFolderId: Long = 0,
    val folderStack: List<Pair<Long, String>> = emptyList(),
    val canManageAll: Boolean = false,
    val currentUserId: String = "",
    val isUploading: Boolean = false,
    val uploadingFileName: String = "",
    val uploadProgress: Float = 0f,
    val isRegisteringUpload: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val isDeleting: Boolean = false,
    val batchDeleteCompleted: Int = 0,
    val batchDeleteTotal: Int = 0,
    val message: String? = null,
    val error: String? = null
) {
    fun canManageItem(item: DiskFileItem): Boolean =
        canManageAll || (currentUserId.isNotBlank() && item.uploadBy.isNotBlank() && item.uploadBy == currentUserId)

    val deletableItems: List<DiskFileItem>
        get() = files.filter { canManageItem(it) }
}

class DiskViewModel(
    private val token: String,
    private val chatId: String,
    initialCanManage: Boolean = false,
    initialCurrentUserId: String = "",
    private val repository: DiskRepository = DiskRepository(),
    private val detailRepository: ConversationDetailRepository = ConversationDetailRepository()
) : ViewModel() {
    private val _state = MutableStateFlow(
        DiskUiState(
            canManageAll = initialCanManage,
            currentUserId = initialCurrentUserId
        )
    )
    val state: StateFlow<DiskUiState> = _state.asStateFlow()

    private var uploadJob: Job? = null

    init {
        refresh()
        verifyGroupPermission()
    }

    private fun verifyGroupPermission() {
        if (token.isBlank() || chatId.isBlank()) return
        viewModelScope.launch {
            detailRepository.getDetail(token, chatId, 2).onSuccess { detail ->
                val isManager = detail.permissionLevel >= 2 ||
                    (detail.ownerId != null && detail.ownerId == _state.value.currentUserId)
                if (isManager && !_state.value.canManageAll) {
                    _state.update { it.copy(canManageAll = true) }
                }
            }
        }
    }

    fun refresh() {
        loadFiles(_state.value.currentFolderId)
        loadSize()
    }

    fun loadFiles(folderId: Long) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            repository.listFiles(token, chatId, folderId)
                .onSuccess { list ->
                    _state.update { current ->
                        val validSelected = current.selectedIds.intersect(
                            list.filter { current.canManageItem(it) }.map { it.id }.toSet()
                        )
                        current.copy(
                            isLoading = false,
                            files = list,
                            currentFolderId = folderId,
                            selectedIds = validSelected,
                            isSelectionMode = current.isSelectionMode && validSelected.isNotEmpty()
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(isLoading = false, error = e.message) }
                }
        }
    }

    fun uploadUriToDisk(
        context: Context,
        uri: Uri,
        fileName: String
    ) {
        if (_state.value.isUploading) return
        val appContext = context.applicationContext
        val targetFolderId = _state.value.currentFolderId
        uploadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isUploading = true,
                    uploadingFileName = fileName,
                    uploadProgress = 0f,
                    isRegisteringUpload = false,
                    error = null
                )
            }

            val uploader = QiniuUploader(
                context = appContext,
                userToken = token,
                uploadType = 3,
                keyPrefix = "disk/"
            )

            val uploadResult = uploader.uploadFromUri(
                context = appContext,
                uri = uri,
                onProgress = { progress ->
                    _state.update { state ->
                        if (state.isUploading) {
                            state.copy(uploadProgress = progress.coerceIn(0f, 1f))
                        } else {
                            state
                        }
                    }
                }
            )

            uploadResult.fold(
                onSuccess = { resp ->
                    _state.update {
                        it.copy(
                            uploadProgress = 1f,
                            isRegisteringUpload = true
                        )
                    }
                    repository.uploadFile(
                        token = token,
                        chatId = chatId,
                        fileSizeBytes = resp.fsize,
                        fileName = fileName,
                        fileMd5WithExt = resp.key.substringAfterLast("/"),
                        fileEtag = resp.hash,
                        qiniuKey = resp.key,
                        folderId = targetFolderId
                    ).onSuccess {
                        _state.update {
                            it.copy(
                                isUploading = false,
                                uploadingFileName = "",
                                uploadProgress = 0f,
                                isRegisteringUpload = false,
                                message = "已上传「$fileName」"
                            )
                        }
                        refresh()
                    }.onFailure { err ->
                        _state.update {
                            it.copy(
                                isUploading = false,
                                uploadingFileName = "",
                                uploadProgress = 0f,
                                isRegisteringUpload = false,
                                error = err.message ?: "写入群云盘失败"
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isUploading = false,
                            uploadingFileName = "",
                            uploadProgress = 0f,
                            isRegisteringUpload = false,
                            error = err.message ?: "上传失败"
                        )
                    }
                }
            )
        }
    }

    fun cancelUpload() {
        uploadJob?.cancel()
        uploadJob = null
        _state.update {
            it.copy(
                isUploading = false,
                uploadingFileName = "",
                uploadProgress = 0f,
                isRegisteringUpload = false,
                message = "已取消上传"
            )
        }
    }

    fun loadSize() {
        viewModelScope.launch {
            repository.getTotalSize(token, chatId)
                .onSuccess { size -> _state.update { it.copy(totalSize = size) } }
        }
    }

    fun enterFolder(folder: DiskFileItem) {
        val stack = _state.value.folderStack + (folder.id to folder.name)
        _state.update {
            it.copy(
                folderStack = stack,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        loadFiles(folder.id)
    }

    fun goBack(): Boolean {
        if (_state.value.isSelectionMode) {
            exitSelectionMode()
            return true
        }
        val stack = _state.value.folderStack
        if (stack.isEmpty()) return false
        val newStack = stack.dropLast(1)
        val parentId = newStack.lastOrNull()?.first ?: 0L
        _state.update {
            it.copy(
                folderStack = newStack,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        loadFiles(parentId)
        return true
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repository.createFolder(token, chatId, name, _state.value.currentFolderId)
                .onSuccess {
                    _state.update { it.copy(message = "已创建文件夹「$name」") }
                    refresh()
                }
                .onFailure { e -> _state.update { it.copy(error = e.message ?: "创建文件夹失败") } }
        }
    }

    fun rename(item: DiskFileItem, newName: String) {
        viewModelScope.launch {
            repository.rename(token, chatId, item.id, item.objectType, newName)
                .onSuccess {
                    _state.update { it.copy(message = "已重命名为「$newName」") }
                    refresh()
                }
                .onFailure { e -> _state.update { it.copy(error = e.message ?: "重命名失败") } }
        }
    }

    fun remove(item: DiskFileItem) {
        if (_state.value.isDeleting) return
        val parentFolderId = _state.value.currentFolderId
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isDeleting = true,
                    batchDeleteCompleted = 0,
                    batchDeleteTotal = 1,
                    error = null
                )
            }
            repository.remove(
                token = token,
                chatId = chatId,
                id = item.id,
                objectType = item.objectType,
                parentFolderId = parentFolderId
            ).onSuccess {
                _state.update {
                    it.copy(
                        isDeleting = false,
                        batchDeleteCompleted = 0,
                        batchDeleteTotal = 0,
                        selectedIds = it.selectedIds - item.id,
                        message = "已删除「${item.name}」"
                    )
                }
                refresh()
            }.onFailure { e ->
                _state.update {
                    it.copy(
                        isDeleting = false,
                        batchDeleteCompleted = 0,
                        batchDeleteTotal = 0,
                        error = e.message ?: "删除失败"
                    )
                }
            }
        }
    }

    fun enterSelectionMode(initialItem: DiskFileItem? = null) {
        _state.update { current ->
            val initialSet = if (initialItem != null && current.canManageItem(initialItem)) {
                setOf(initialItem.id)
            } else {
                emptySet()
            }
            current.copy(
                isSelectionMode = true,
                selectedIds = initialSet
            )
        }
    }

    fun exitSelectionMode() {
        _state.update {
            it.copy(
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
    }

    fun toggleSelection(item: DiskFileItem) {
        _state.update { current ->
            if (!current.canManageItem(item)) return@update current
            val next = if (item.id in current.selectedIds) {
                current.selectedIds - item.id
            } else {
                current.selectedIds + item.id
            }
            current.copy(
                isSelectionMode = true,
                selectedIds = next
            )
        }
    }

    fun toggleSelectAllDeletable() {
        _state.update { current ->
            val allDeletableIds = current.deletableItems.map { it.id }.toSet()
            val next = if (allDeletableIds.isNotEmpty() && current.selectedIds.containsAll(allDeletableIds)) {
                emptySet()
            } else {
                allDeletableIds
            }
            current.copy(selectedIds = next)
        }
    }

    fun removeSelected() {
        val snapshot = _state.value
        if (snapshot.isDeleting || snapshot.selectedIds.isEmpty()) return
        val targets = snapshot.files.filter { it.id in snapshot.selectedIds && snapshot.canManageItem(it) }
        if (targets.isEmpty()) return
        val parentFolderId = snapshot.currentFolderId

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isDeleting = true,
                    batchDeleteCompleted = 0,
                    batchDeleteTotal = targets.size,
                    error = null
                )
            }

            var successCount = 0
            var firstError: String? = null
            // Delete files first, then folders
            val orderedTargets = targets.sortedBy { if (it.isFolder) 1 else 0 }

            for ((index, target) in orderedTargets.withIndex()) {
                repository.remove(
                    token = token,
                    chatId = chatId,
                    id = target.id,
                    objectType = target.objectType,
                    parentFolderId = parentFolderId
                ).onSuccess {
                    successCount++
                }.onFailure { err ->
                    if (firstError == null) {
                        firstError = err.message ?: "删除「${target.name}」失败"
                    }
                }
                _state.update {
                    it.copy(batchDeleteCompleted = index + 1)
                }
            }

            val failedCount = targets.size - successCount
            _state.update {
                it.copy(
                    isDeleting = false,
                    batchDeleteCompleted = 0,
                    batchDeleteTotal = 0,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                    message = when {
                        failedCount == 0 -> "已删除 $successCount 项"
                        successCount > 0 -> "已删除 $successCount 项，$failedCount 项失败（${firstError.orEmpty()}）"
                        else -> null
                    },
                    error = if (successCount == 0) (firstError ?: "批量删除失败") else null
                )
            }
            refresh()
        }
    }

    fun jumpTo(folderId: Long, stack: List<Pair<Long, String>>) {
        _state.update {
            it.copy(
                folderStack = stack,
                isSelectionMode = false,
                selectedIds = emptySet()
            )
        }
        loadFiles(folderId)
    }

    fun clearError() = _state.update { it.copy(error = null) }
    fun clearMessage() = _state.update { it.copy(message = null) }
}