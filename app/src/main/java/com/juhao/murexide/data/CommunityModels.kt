package com.juhao.murexide.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.math.BigDecimal

fun formatRewardAmount(amount: Double): String =
    BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString()

@Serializable
data class BaListResponse(
    val code: Int,
    val data: BaListData?,
    val msg: String
)

@Serializable
data class BaListData(
    val ba: List<BaItem>,
    val total: Int
)

@Serializable
data class BaItem(
    val id: Int,
    val name: String,
    val avatar: String,
    val memberNum: Int = 0,
    val postNum: Int = 0,
    val groupNum: Int = 0,
    val isFollowed: String? = null
)

@Serializable
data class BaCreateListResponse(
    val code: Int,
    val data: BaCreateListData?,
    val msg: String
)

@Serializable
data class BaCreateListData(
    val ba: List<BaItem> = emptyList()
)

@Serializable
data class PostListResponse(
    val code: Int,
    val data: PostListData?,
    val msg: String
)

@Serializable
data class PostListData(
    val posts: List<PostItem>,
    val total: Int
)

@Serializable
data class PostItem(
    val id: Int,
    val baId: Int,
    val senderId: String,
    val senderNickname: String,
    val senderAvatar: String,
    val title: String,
    val content: String,
    val contentType: Int,
    val createTimeText: String,
    val likeNum: Int,
    val commentNum: Int,
    val collectNum: Int,
    val isLiked: String,
    val isCollected: Int,
    val isReward: Int,
    val group: GroupInfo? = null,
    val isSticky: Long = 0,
    val amountNum: Double = 0.0
)

@Serializable
data class GroupInfo(
    val groupId: String,
    val name: String,
    val avatarUrl: String,
    val headcount: Int
)

@Serializable
data class PostDetailResponse(
    val code: Int,
    val data: PostDetailData? = null,
    val msg: String
)

@Serializable
data class PostDetailData(
    val ba: BaDetail? = null,
    val isAdmin: Int = 0,
    val post: PostDetail
)

@Serializable
data class BaDetail(
    val id: Int,
    val name: String,
    val avatar: String,
    val memberNum: Int = 0,
    val postNum: Int = 0,
    val groupNum: Int = 0,
    val createTimeText: String = "",
    val isFollowed: String? = null
)

@Serializable
data class PostDetail(
    val id: Int,
    val baId: Int,
    val senderId: String,
    val senderNickname: String,
    val senderAvatar: String,
    val title: String,
    val content: String,
    val contentType: Int,
    val createTimeText: String,
    val likeNum: Int,
    val commentNum: Int,
    val collectNum: Int,
    val isLiked: Int = 0,
    val isCollected: Int = 0,
    val isReward: Int = 0,
    val isVip: Int = 0,
    val group: GroupInfo? = null,
    val isSticky: Long = 0,
    val amountNum: Double = 0.0
)

@Serializable
data class CommentListResponse(
    val code: Int,
    val data: CommentListData? = null,
    val msg: String
)

@Serializable
data class CommentListData(
    val comments: List<CommentItem> = emptyList(),
    val isAdmin: Int = 0,
    val total: Int = 0
)

@Serializable
data class CommentItem(
    val id: Int,
    val postId: Int,
    val parentId: Int = 0,
    val senderId: String,
    val content: String,
    val createTimeText: String,
    val likeNum: Int = 0,
    val repliesNum: Int = 0,
    val amountNum: Double = 0.0,
    val senderNickname: String,
    val senderAvatar: String,
    val isLiked: String = "0",
    val isReward: Int = 0,
    val isVip: Int = 0,
    val replies: List<CommentItem> = emptyList()
)

@Serializable
data class BaInfoResponse(
    val code: Int,
    val data: BaInfoData?,
    val msg: String
)

@Serializable
data class BaInfoData(
    val ba: BaDetail
)

@Serializable
data class CreateBaResponse(
    val code: Int,
    val data: CreateBaData? = null,
    val msg: String
)

@Serializable
data class CreateBaData(
    val id: Int = 0
)

@Serializable
data class CreatePostResponse(
    val code: Int,
    val data: CreatePostData? = null,
    val msg: String
)

@Serializable
data class CreatePostData(
    val audioUrl: Int? = null
)

@Serializable
data class SearchResponse(
    val code: Int = 0,
    val msg: String = "",
    val data: SearchData? = null
)

@Serializable
data class SearchData(
    val ba: List<BaItem> = emptyList(),
    val posts: List<SearchPostItem> = emptyList()
)

@Serializable
data class SearchPostItem(
    val id: Int = 0,
    val baId: Int = 0,
    val senderId: String = "",
    val senderNickname: String = "",
    val senderAvatar: String = "",
    val title: String = "",
    val content: String = "",
    val contentType: Int = 1,
    val createTimeText: String = "",
    val likeNum: Int = 0,
    val commentNum: Int = 0,
    val collectNum: Int = 0,
    val isLiked: Int = 0,
    val isCollected: Int = 0,
    val isReward: Int = 0,
    val group: GroupInfo? = null,
    val amountNum: Double = 0.0
) {
    fun toPostItem(): PostItem = PostItem(
        id = id,
        baId = baId,
        senderId = senderId,
        senderNickname = senderNickname,
        senderAvatar = senderAvatar,
        title = title,
        content = content,
        contentType = contentType,
        createTimeText = createTimeText,
        likeNum = likeNum,
        commentNum = commentNum,
        collectNum = collectNum,
        isLiked = if (isLiked == 1) "1" else "0",
        isCollected = isCollected,
        isReward = isReward,
        group = group,
        amountNum = amountNum
    )
}

@Serializable
data class RewardListResponse(
    val code: Int = 0,
    val data: RewardListData? = null,
    val msg: String = ""
)

@Serializable
data class RewardListData(
    val rewards: List<RewardItem> = emptyList(),
    val total: Int = 0
)

@Serializable
data class RewardItem(
    val id: Int = 0,
    val senderId: String = "",
    val recvId: String = "",
    val postId: Int = 0,
    val commentId: Int = 0,
    val amount: Double = 0.0,
    val recvAmount: Double = 0.0,
    val createTime: Long = 0,
    val reason: String = "",
    val remark: String = "",
    val post: RewardPost? = null,
    val sender: RewardUser? = null,
    val comment: RewardComment? = null
)

@Serializable
data class RewardPost(
    val id: Int = 0,
    val baId: Int = 0,
    val senderId: String = "",
    val title: String = "",
    val content: String = "",
    val contentType: Int = 1,
    val createTime: Long = 0,
    val createTimeText: String = "",
    val amountNum: Double = 0.0,
    val senderNickname: String = "",
    val senderAvatar: String = ""
)

@Serializable
data class RewardUser(
    val id: Int = 0,
    @SerialName("user_id") val userId: String = "",
    val nickname: String = "",
    @SerialName("avatar_url") val avatarUrl: String = ""
)

@Serializable
data class RewardComment(
    val id: Int = 0,
    val postId: Int = 0,
    val parentId: Int = 0,
    val senderId: String = "",
    val content: String = "",
    val createTime: Long = 0,
    val createTimeText: String = "",
    val amountNum: Double = 0.0,
    val senderNickname: String = "",
    val senderAvatar: String = ""
)

@Serializable
data class FollowerListResponse(
    val code: Int,
    val data: FollowerListData? = null,
    val msg: String
)

@Serializable
data class FollowerListData(
    val followers: List<FollowerItem> = emptyList(),
    val total: Int = 0
)

@Serializable
data class FollowerItem(
    val id: Int = 0,
    val baId: Int = 0,
    val userId: String = "",
    val userLevel: Int = 0,
    val nickname: String = "",
    val avatarUrl: String = "",
    val followSource: Int = 0,
    val createTime: Long = 0,
    val vipUserid: String = "",
    val vipEndTime: Long = 0
)
