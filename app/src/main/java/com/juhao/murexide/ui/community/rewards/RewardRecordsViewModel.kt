package com.juhao.murexide.ui.community.rewards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.RewardItem
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.CommunityRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RewardRecordsViewModel(
    private val accountStorage: AccountStorage
) : ViewModel() {

    private var repository: CommunityRepository? = null
    private val pageSize = 20
    private var loadGeneration = 0L

    private val _uiState = MutableStateFlow(RewardRecordsUiState())
    val uiState: StateFlow<RewardRecordsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val token = accountStorage.getCurrentToken()
            if (token == null) {
                _uiState.update { it.copy(isLoading = false, error = "请先登录") }
                return@launch
            }
            repository = CommunityRepository(token)
            loadRecords(reset = true)
        }
    }

    fun selectType(type: String) {
        if (_uiState.value.type == type) return
        _uiState.update {
            it.copy(
                type = type,
                records = emptyList(),
                currentPage = 0,
                total = 0,
                hasMore = false,
                error = null
            )
        }
        loadRecords(reset = true)
    }

    fun loadRecords(reset: Boolean) {
        val repo = repository ?: return
        val state = _uiState.value
        if (reset) {
            if (state.isRefreshing) return
        } else {
            if (state.isLoading || state.isRefreshing || state.isLoadingMore || !state.hasMore) return
        }
        val type = state.type
        val nextPage = if (reset) 1 else state.currentPage + 1
        val generation = ++loadGeneration
        viewModelScope.launch {
            _uiState.update {
                when {
                    reset && it.records.isEmpty() -> it.copy(isLoading = true, isLoadingMore = false, error = null)
                    reset -> it.copy(isRefreshing = true, isLoadingMore = false, error = null)
                    else -> it.copy(isLoadingMore = true, error = null)
                }
            }
            repo.getRewardRecords(typ = type, size = pageSize, page = nextPage)
                .onSuccess { data ->
                    if (generation != loadGeneration || _uiState.value.type != type) return@onSuccess
                    _uiState.update { current ->
                        val base = if (reset) emptyList() else current.records
                        val merged = (base + data.rewards).distinctBy { it.id }
                        current.copy(
                            records = merged,
                            total = data.total,
                            currentPage = nextPage,
                            hasMore = data.rewards.isNotEmpty() && merged.size < data.total,
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = null
                        )
                    }
                }
                .onFailure { error ->
                    if (generation != loadGeneration || _uiState.value.type != type) return@onFailure
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = error.message ?: "获取打赏记录失败"
                        )
                    }
                }
        }
    }

    fun loadMore() = loadRecords(reset = false)

    fun refresh() = loadRecords(reset = true)
}

data class RewardRecordsUiState(
    val type: String = "post",
    val records: List<RewardItem> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 0,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val error: String? = null
)
