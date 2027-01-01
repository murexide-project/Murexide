package com.juhao.murexide.ui.community.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.juhao.murexide.data.*
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.CommunityRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PostDetailViewModel(
    private val accountStorage: AccountStorage,
    private val postId: Int
) : ViewModel() {

    private var repository: CommunityRepository? = null
    private var isDetailLoading = false
    private val commentPageSize = 10
    private val commentLikes = mutableMapOf<Int, Pair<String, Int>>()
    private var pendingCommentsRefresh = false
    private val pendingReplyRefreshes = mutableSetOf<Int>()

    private fun reconcileLikes(comments: List<CommentItem>): List<CommentItem> = comments.map { comment ->
        val like = commentLikes[comment.id]
        comment.copy(
            isLiked = like?.first ?: comment.isLiked,
            likeNum = like?.second ?: comment.likeNum,
            replies = reconcileLikes(comment.replies)
        )
    }

    private fun findComment(id: Int, comments: List<CommentItem>): CommentItem? {
        comments.forEach { comment ->
            if (comment.id == id) return comment
            findComment(id, comment.replies)?.let { return it }
        }
        return null
    }

    private val _uiState = MutableStateFlow(PostDetailUiState())
    val uiState: StateFlow<PostDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val token = accountStorage.getCurrentToken()
            if (token == null) {
                _uiState.update {
                    it.copy(
                        error = "请先登录",
                        isLoadingDetail = false
                    )
                }
                return@launch
            }

            val currentUid = accountStorage.getCurrentUserId().orEmpty()
            _uiState.update { it.copy(currentUserId = currentUid) }
            repository = CommunityRepository(token)

            loadDetail()
            loadComments(reset = true)
        }
    }
    
    private val _isSharing = MutableStateFlow(false)
    val isSharing: StateFlow<Boolean> = _isSharing.asStateFlow()
    
    fun sharePost(targets: List<ForwardTarget>, onResult: (Boolean, String?) -> Unit) {
        val post = _uiState.value.post
        if (post == null) {
            onResult(false, "文章未加载")
            return
        }
        if (_isSharing.value) return
        viewModelScope.launch {
            repository?.let {
                _isSharing.value = true
                it.forwardPost(post.id, targets)
                    .onSuccess {
                        _isSharing.value = false
                        onResult(true, null)
                    }
                    .onFailure { e ->
                        _isSharing.value = false
                        onResult(false, e.message ?: "分享失败")
                    }
            }
        }
    }

    fun loadDetail() {
        if (isDetailLoading) return
        if (_uiState.value.post != null) return
        fetchDetail()
    }

    fun refreshDetail() {
        if (isDetailLoading) return
        fetchDetail()
    }

    private fun fetchDetail() {
        val repo = repository ?: return

        isDetailLoading = true
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDetail = true, error = null) }

            repo.getPostDetail(postId)
                .onSuccess { data ->
                    val uid = accountStorage.getCurrentUserId().orEmpty()
                    _uiState.update {
                        it.copy(
                            currentUserId = uid.ifBlank { it.currentUserId },
                            post = data.post,
                            ba = data.ba,
                            isLoadingDetail = false,
                            isManageEnabled = data.post.senderId == uid,
                            isBaManager = it.isBaManager || data.isAdmin == 1
                        )
                    }
                    isDetailLoading = false
                    checkBaManagerAccess(data.ba?.id ?: data.post.baId)
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            error = "加载详情失败: ${e.message}"
                        )
                    }
                    isDetailLoading = false
                }
        }
    }

    private fun checkBaManagerAccess(baId: Int) {
        val repo = repository ?: return
        val userId = accountStorage.getCurrentUserIdSync() ?: return
        viewModelScope.launch {
            repo.getBaListByCreate(userId)
                .onSuccess { list ->
                    if (list.any { it.id == baId }) {
                        _uiState.update { it.copy(isBaManager = true) }
                    } else {
                        repo.getBaFollowers(baId, size = 1, page = 1)
                            .onSuccess {
                                _uiState.update { it.copy(isBaManager = true) }
                            }
                    }
                }
        }
    }

    fun loadComments(reset: Boolean) {
        val repo = repository ?: return

        val state = _uiState.value
        if (state.isLoadingComments) {
            if (reset) pendingCommentsRefresh = true
            return
        }
        if (!reset && !state.hasMoreComments) return

        val nextPage = if (reset) 1 else state.commentPage + 1
        _uiState.update { it.copy(isLoadingComments = true) }

        viewModelScope.launch {

            repo.getCommentList(postId, size = commentPageSize, page = nextPage)
                .onSuccess { data ->
                    val currentComments = if (reset) emptyList() else _uiState.value.comments
                    val merged = reconcileLikes((currentComments + data.comments).distinctBy { it.id })

                    _uiState.update {
                        it.copy(
                            comments = merged,
                            commentTotal = data.total,
                            commentPage = nextPage,
                            hasMoreComments = data.comments.size >= commentPageSize &&
                                    merged.size < data.total,
                            isLoadingComments = false,
                            isBaManager = it.isBaManager || data.isAdmin == 1,
                            error = if (it.error?.contains("评论") == true) null else it.error
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isLoadingComments = false, commentError = error.message ?: "加载评论失败")
                    }
                }
            if (pendingCommentsRefresh) {
                pendingCommentsRefresh = false
                loadComments(reset = true)
            }
        }
    }

    fun loadMoreComments() = loadComments(reset = false)

    fun loadReplies(commentId: Int, refresh: Boolean = false) {
        val repo = repository ?: return
        val current = _uiState.value.replyStates[commentId] ?: CommentRepliesState()
        if (current.isLoading) {
            if (refresh) pendingReplyRefreshes.add(commentId)
            return
        }
        if (!refresh && current.retryPage == null && current.page > 0 && !current.hasMore) return
        val page = if (refresh) 1 else current.retryPage ?: (current.page + 1)
        _uiState.update {
            it.copy(replyStates = it.replyStates + (commentId to current.copy(isLoading = true, error = null)))
        }
        viewModelScope.launch {
            repo.getCommentReplyList(commentId, size = commentPageSize, page = page)
                .onSuccess { data ->
                    _uiState.update { state ->
                        val latest = state.replyStates[commentId] ?: current
                        val previous = if (page == 1) emptyList() else latest.replies
                        val merged = reconcileLikes((previous + data.comments).distinctBy { it.id })
                        state.copy(replyStates = state.replyStates + (commentId to latest.copy(
                            replies = merged,
                            page = page,
                            total = data.total,
                            hasMore = data.comments.isNotEmpty() && merged.size < data.total &&
                                (page == 1 || merged.size > previous.size),
                            isLoading = false,
                            retryPage = null,
                            error = null
                        )))
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        val latest = state.replyStates[commentId] ?: current
                        state.copy(replyStates = state.replyStates + (commentId to latest.copy(
                            isLoading = false,
                            retryPage = page,
                            error = error.message ?: "加载回复失败"
                        )))
                    }
                }
            if (pendingReplyRefreshes.remove(commentId)) loadReplies(commentId, refresh = true)
        }
    }

    fun toggleCommentLike(commentId: Int) {
        val repo = repository ?: return
        val state = _uiState.value
        if (commentId in state.likingCommentIds) return
        val comment = state.replyStates.values.firstNotNullOfOrNull { findComment(commentId, it.replies) }
            ?: findComment(commentId, state.comments)
            ?: return
        _uiState.update { it.copy(likingCommentIds = it.likingCommentIds + commentId) }
        viewModelScope.launch {
            repo.toggleCommentLike(commentId)
                .onSuccess {
                    val liked = comment.isLiked != "1"
                    commentLikes[commentId] = (if (liked) "1" else "0") to
                        (comment.likeNum + if (liked) 1 else -1).coerceAtLeast(0)
                    _uiState.update { latest ->
                        latest.copy(
                            comments = reconcileLikes(latest.comments),
                            replyStates = latest.replyStates.mapValues { (_, replies) ->
                                replies.copy(replies = reconcileLikes(replies.replies))
                            }
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(commentError = error.message ?: "点赞失败") }
                }
            _uiState.update { it.copy(likingCommentIds = it.likingCommentIds - commentId) }
        }
    }

    fun clearCommentError() {
        _uiState.update { it.copy(commentError = null) }
    }

    fun toggleLike() {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return

        viewModelScope.launch {
            repo.toggleLike(post.id).onSuccess {
                val liked = post.isLiked == 0
                _uiState.update { state ->
                    state.copy(
                        post = post.copy(
                            isLiked = if (liked) 1 else 0,
                            likeNum = if (liked) post.likeNum + 1 else (post.likeNum - 1).coerceAtLeast(0)
                        )
                    )
                }
            }
        }
    }

    fun toggleCollect() {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return

        viewModelScope.launch {
            repo.toggleCollect(post.id).onSuccess {
                val collected = post.isCollected == 0
                _uiState.update { state ->
                    state.copy(
                        post = post.copy(
                            isCollected = if (collected) 1 else 0,
                            collectNum = if (collected) post.collectNum + 1 else (post.collectNum - 1).coerceAtLeast(0)
                        )
                    )
                }
            }
        }
    }

    fun submitComment(content: String, commentId: Int = 0, onResult: (Boolean) -> Unit = {}) {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return
        val trimmed = content.trim()
        if (trimmed.isEmpty() || _uiState.value.isSendingComment) return
        _uiState.update { it.copy(isSendingComment = true) }

        viewModelScope.launch {
            repo.createComment(postId = post.id, commentId = commentId, content = trimmed)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            post = state.post?.copy(commentNum = state.post.commentNum + 1),
                            comments = state.comments.map { comment ->
                                if (comment.id == commentId) comment.copy(repliesNum = comment.repliesNum + 1) else comment
                            },
                            commentTotal = if (commentId == 0) state.commentTotal + 1 else state.commentTotal,
                            isSendingComment = false
                        )
                    }
                    if (commentId > 0) {
                        loadReplies(commentId, refresh = true)
                    } else {
                        loadComments(reset = true)
                    }
                    onResult(true)
                }
                .onFailure {
                    _uiState.update { it.copy(isSendingComment = false) }
                    onResult(false)
                }
        }
    }

    fun deletePost() {
        val repo = repository ?: return

        viewModelScope.launch {
            repo.deletePost(postId).onSuccess {
                _uiState.update { it.copy(isDeleted = true) }
            }
        }
    }

    fun deleteComment(commentId: Int, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val repo = repository ?: return
        val state = _uiState.value
        if (commentId in state.deletingCommentIds) return
        _uiState.update { it.copy(deletingCommentIds = it.deletingCommentIds + commentId) }
        viewModelScope.launch {
            repo.deleteComment(commentId = commentId, postId = postId)
                .onSuccess {
                    _uiState.update { latest ->
                        val wasRoot = latest.comments.any { it.id == commentId }
                        val updatedComments = removeCommentRecursive(latest.comments, commentId)
                        val updatedReplyStates = latest.replyStates
                            .filterKeys { it != commentId }
                            .mapValues { (_, rs) ->
                                val before = rs.replies.size
                                val filtered = removeCommentRecursive(rs.replies, commentId)
                                val removedCount = (before - filtered.size).coerceAtLeast(0)
                                rs.copy(
                                    replies = filtered,
                                    total = (rs.total - removedCount).coerceAtLeast(0)
                                )
                            }
                        latest.copy(
                            comments = updatedComments,
                            replyStates = updatedReplyStates,
                            commentTotal = if (wasRoot) {
                                (latest.commentTotal - 1).coerceAtLeast(0)
                            } else {
                                latest.commentTotal
                            },
                            post = latest.post?.copy(
                                commentNum = (latest.post.commentNum - 1).coerceAtLeast(0)
                            ),
                            deletingCommentIds = latest.deletingCommentIds - commentId
                        )
                    }
                    onResult(true, null)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(deletingCommentIds = it.deletingCommentIds - commentId) }
                    onResult(false, error.message ?: "删除评论失败")
                }
        }
    }

    private fun removeCommentRecursive(list: List<CommentItem>, targetId: Int): List<CommentItem> =
        list.filterNot { it.id == targetId }.map { item ->
            val hadChild = item.replies.any { it.id == targetId }
            val nextReplies = removeCommentRecursive(item.replies, targetId)
            item.copy(
                replies = nextReplies,
                repliesNum = if (hadChild) (item.repliesNum - 1).coerceAtLeast(0) else item.repliesNum
            )
        }

    fun toggleSticky(onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return
        if (_uiState.value.isTogglingSticky) return
        _uiState.update { it.copy(isTogglingSticky = true) }
        viewModelScope.launch {
            repo.toggleSticky(post.id)
                .onSuccess {
                    _uiState.update { state ->
                        val latest = state.post ?: post
                        val pinned = latest.isSticky == 0L
                        state.copy(
                            post = latest.copy(
                                isSticky = if (pinned) System.currentTimeMillis() / 1000L else 0L
                            ),
                            isTogglingSticky = false
                        )
                    }
                    onResult(true, null)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isTogglingSticky = false) }
                    onResult(false, error.message ?: "操作失败")
                }
        }
    }

    fun rewardPost(amount: Double, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return
        if (_uiState.value.isRewarding) return
        if (amount <= 0.0) {
            onResult(false, "请输入正确的打赏金额")
            return
        }
        _uiState.update { it.copy(isRewarding = true) }
        viewModelScope.launch {
            repo.rewardPost(post.id, post.senderId, amount)
                .onSuccess {
                    _uiState.update { state ->
                        val latest = state.post ?: post
                        state.copy(
                            post = latest.copy(
                                amountNum = latest.amountNum + amount,
                                isReward = 1
                            ),
                            isRewarding = false
                        )
                    }
                    onResult(true, null)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isRewarding = false) }
                    onResult(false, error.message ?: "打赏失败")
                }
        }
    }

    fun rewardComment(commentId: Int, amount: Double, onResult: (Boolean, String?) -> Unit = { _, _ -> }) {
        val repo = repository ?: return
        val post = _uiState.value.post ?: return
        if (_uiState.value.isRewarding) return
        if (amount <= 0.0) {
            onResult(false, "请输入正确的打赏金额")
            return
        }
        _uiState.update { it.copy(isRewarding = true) }
        viewModelScope.launch {
            repo.rewardComment(post.id, commentId, amount)
                .onSuccess {
                    _uiState.update { state ->
                        state.copy(
                            comments = addCommentReward(state.comments, commentId, amount),
                            replyStates = state.replyStates.mapValues { (_, replies) ->
                                replies.copy(replies = addCommentReward(replies.replies, commentId, amount))
                            },
                            isRewarding = false
                        )
                    }
                    onResult(true, null)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isRewarding = false) }
                    onResult(false, error.message ?: "打赏失败")
                }
        }
    }

    private fun addCommentReward(
        comments: List<CommentItem>,
        commentId: Int,
        amount: Double
    ): List<CommentItem> = comments.map { comment ->
        if (comment.id == commentId) {
            comment.copy(
                amountNum = comment.amountNum + amount,
                isReward = 1
            )
        } else if (comment.replies.isNotEmpty()) {
            comment.copy(replies = addCommentReward(comment.replies, commentId, amount))
        } else {
            comment
        }
    }
}

data class CommentRepliesState(
    val replies: List<CommentItem> = emptyList(),
    val page: Int = 0,
    val total: Int = 0,
    val hasMore: Boolean = true,
    val retryPage: Int? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

data class PostDetailUiState(
    val currentUserId: String = "",
    val post: PostDetail? = null,
    val ba: BaDetail? = null,
    val comments: List<CommentItem> = emptyList(),
    val replyStates: Map<Int, CommentRepliesState> = emptyMap(),
    val likingCommentIds: Set<Int> = emptySet(),
    val deletingCommentIds: Set<Int> = emptySet(),
    val isSendingComment: Boolean = false,
    val commentError: String? = null,
    val commentTotal: Int = 0,
    val commentPage: Int = 0,
    val hasMoreComments: Boolean = true,
    val isLoadingDetail: Boolean = true,
    val isLoadingComments: Boolean = false,
    val isManageEnabled: Boolean = false,
    val isBaManager: Boolean = false,
    val isTogglingSticky: Boolean = false,
    val isRewarding: Boolean = false,
    val isDeleted: Boolean = false,
    val error: String? = null
)

