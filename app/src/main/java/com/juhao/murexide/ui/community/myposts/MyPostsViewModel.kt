package com.juhao.murexide.ui.community.myposts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.PostItem
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.CommunityRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MyPostsViewModel(
    private val accountStorage: AccountStorage
) : ViewModel() {

    private var repository: CommunityRepository? = null
    private val pageSize = 20
    private var loadJob: Job? = null

    private val _uiState = MutableStateFlow(MyPostsUiState())
    val uiState: StateFlow<MyPostsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val token = accountStorage.getCurrentToken()
            if (token == null) {
                _uiState.update { it.copy(isLoading = false, error = "请先登录") }
                return@launch
            }
            repository = CommunityRepository(token)
            loadPosts(reset = true)
        }
    }

    fun selectTab(tabIndex: Int) {
        val clamped = tabIndex.coerceIn(0, 1)
        if (_uiState.value.selectedTabIndex == clamped) return
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedTabIndex = clamped,
                posts = emptyList(),
                currentPage = 0,
                total = 0,
                hasMore = false,
                isLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                error = null
            )
        }
        loadPosts(reset = true)
    }

    fun loadPosts(reset: Boolean) {
        val repo = repository ?: return
        val state = _uiState.value
        if (!reset && (state.isLoadingMore || !state.hasMore)) return

        val tabIndex = state.selectedTabIndex
        val nextPage = if (reset) 1 else state.currentPage + 1
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                if (reset) {
                    it.copy(
                        isLoading = it.posts.isEmpty(),
                        isRefreshing = it.posts.isNotEmpty(),
                        error = null
                    )
                } else {
                    it.copy(isLoadingMore = true)
                }
            }
            val result = if (tabIndex == 1) {
                repo.getMyCollectedPosts(size = pageSize, page = nextPage)
            } else {
                repo.getMyPostList(size = pageSize, page = nextPage)
            }
            result
                .onSuccess { data ->
                    if (_uiState.value.selectedTabIndex != tabIndex) return@onSuccess
                    val merged = if (reset) {
                        data.posts
                    } else {
                        (_uiState.value.posts + data.posts).distinctBy { it.id }
                    }
                    _uiState.update {
                        it.copy(
                            posts = merged,
                            total = data.total,
                            currentPage = nextPage,
                            hasMore = data.posts.isNotEmpty() && merged.size < data.total,
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = null
                        )
                    }
                }
                .onFailure { e ->
                    if (_uiState.value.selectedTabIndex != tabIndex) return@onFailure
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            error = e.message
                        )
                    }
                }
        }
    }

    fun toggleLike(post: PostItem) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.toggleLike(post.id).onSuccess {
                val nowLiked = post.isLiked != "1"
                _uiState.update { state ->
                    state.copy(
                        posts = state.posts.map { item ->
                            if (item.id == post.id) {
                                item.copy(
                                    isLiked = if (nowLiked) "1" else "0",
                                    likeNum = (item.likeNum + if (nowLiked) 1 else -1).coerceAtLeast(0)
                                )
                            } else item
                        }
                    )
                }
            }
        }
    }

    fun toggleCollect(post: PostItem) {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.toggleCollect(post.id).onSuccess {
                val nowCollected = post.isCollected == 0
                _uiState.update { state ->
                    val updatedList = if (!nowCollected && state.selectedTabIndex == 1) {
                        state.posts.filterNot { it.id == post.id }
                    } else {
                        state.posts.map { item ->
                            if (item.id == post.id) {
                                item.copy(
                                    isCollected = if (nowCollected) 1 else 0,
                                    collectNum = (item.collectNum + if (nowCollected) 1 else -1).coerceAtLeast(0)
                                )
                            } else item
                        }
                    }
                    state.copy(posts = updatedList)
                }
            }
        }
    }

    fun loadMore() = loadPosts(reset = false)

    fun refresh() = loadPosts(reset = true)
}

data class MyPostsUiState(
    val selectedTabIndex: Int = 0,
    val posts: List<PostItem> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 0,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val error: String? = null
)
