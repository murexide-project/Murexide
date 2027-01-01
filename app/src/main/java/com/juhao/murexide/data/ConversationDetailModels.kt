package com.juhao.murexide.data

import kotlinx.serialization.Serializable

@Serializable
data class UserMedal(
    val id: Long = 0L,
    val name: String = "",
    val sort: Long = 0L
)

@Serializable
data class ExtraRemarkItem(
    val key: String = "",
    val value: String = ""
)

/**
 * 会话详情统一数据模型（用户 / 群聊 / 机器人）
 */
@Serializable
data class ConversationDetail(
    val chatId: String,
    val chatType: Int,
    val name: String,
    val avatarUrl: String,
    val introduction: String = "",
    // 群聊
    val groupId: String? = null,
    val memberCount: Long? = null,
    val ownerId: String? = null,
    val groupCode: String? = null,
    val categoryName: String? = null,
    val categoryId: Long? = null,
    val myGroupNickname: String? = null,
    val isPrivate: Boolean = false,
    val isGag: Boolean = false,
    val gagUntilTimestamp: Long? = null,
    val autoDeleteMessage: Long = 0L,
    val recommendation: Boolean = false,
    val doNotDisturb: Boolean = false,
    // 群聊设置（权限与开关）
    val permissionLevel: Int = 0,      // 群主 100 / 管理员 2 / 普通 0
    val directJoin: Boolean = false,   // 进群免审核
    val historyMsg: Boolean = false,   // 新成员可见历史消息
    val hideGroupMembers: Boolean = false, // 隐藏群成员
    val limitedMsgType: String = "",   // 被限制的消息类型，如 "1,2,3"
    val denyMembersUploadToGroupDisk: Boolean = false, // 禁止成员上传到群云盘
    // 用户
    val nameId: Long? = null,
    val registerTime: String? = null,
    val lastActiveTime: String? = null,
    val onlineDay: Int? = null,
    val continuousOnlineDay: Int? = null,
    val ipGeo: String? = null,
    val isVip: Boolean = false,
    val vipExpiredTime: Long? = null,
    val banTime: Long? = null,
    val gender: Int = 3,
    val birthday: Long? = null,
    val city: String? = null,
    val district: String? = null,
    val address: String? = null,
    val remarkName: String? = null,
    val remarkPhone: String? = null,
    val extraRemarks: List<ExtraRemarkItem> = emptyList(),
    val medals: List<UserMedal> = emptyList(),
    // 机器人
    val createBy: String? = null,
    val createTime: Long? = null,
    val usageCount: Long? = null,
    val groupLimit: Boolean = false,
    val isStop: Boolean = false
)

/** The conversation list is the local source of truth after an in-app mute change. */
internal fun ConversationDetail.withCachedMuteState(muted: Boolean?): ConversationDetail =
    if (muted == null) this else copy(doNotDisturb = muted)

data class ConversationDetailUiState(
    val isLoading: Boolean = true,
    val detail: ConversationDetail? = null,
    val error: String? = null,
    // 添加/进入聊天
    val isAdded: Boolean? = null,   // null 表示尚未查询完成
    val isAdding: Boolean = false,
    val message: String? = null,
    val selectedTab: Int = 0,
    val members: List<GroupMember> = emptyList(),
    val memberKeyword: String = "",
    val isLoadingMembers: Boolean = false,
    val isLoadingMoreMembers: Boolean = false,
    val membersPage: Int = 1,
    val hasMoreMembers: Boolean = true,
    val groupBots: List<BotItem> = emptyList(),
    val isLoadingGroupBots: Boolean = false,
    val hasLoadedGroupBots: Boolean = false,
    // 群机器人管理
    val removeBotTarget: BotItem? = null,
    val showRemoveBotConfirm: Boolean = false,
    val botPermissionTarget: BotItem? = null,
    val showBotPermissionDialog: Boolean = false,
    val botPermission: GroupBotPermission = GroupBotPermission(),
    val isLoadingBotPermission: Boolean = false,
    val isSavingBotPermission: Boolean = false,
    // 群机器人设置（表单）
    val botSettingsTarget: BotItem? = null,
    val showBotSettingsDialog: Boolean = false,
    val botSettingsItems: List<BotUserSettingsItem> = emptyList(),
    val isLoadingBotSettings: Boolean = false,
    val isSavingBotSettings: Boolean = false,
    val mediaMessages: List<MessageItem> = emptyList(),
    val createdBoards: List<BaItem> = emptyList(),
    val isLoadingCreatedBoards: Boolean = false,
    val hasLoadedCreatedBoards: Boolean = false,
    val createdStickerPacks: List<StickerDirectoryPack> = emptyList(),
    val createdStickerPackCovers: Map<Long, String> = emptyMap(),
    val isLoadingCreatedStickerPacks: Boolean = false,
    val hasLoadedCreatedStickerPacks: Boolean = false,
    val fileMessages: List<MessageItem> = emptyList(),
    val historyAnchorMessageId: String? = null,
    val mediaImageAnchor: Long = 0L,
    val isLoadingHistory: Boolean = false,
    val hasMoreHistory: Boolean = true,
    val isChangingMute: Boolean = false,
    val kickTarget: GroupMember? = null,
    val gagTarget: GroupMember? = null,
    val adminTarget: GroupMember? = null,
    val showKickConfirm: Boolean = false,
    val showGagDialog: Boolean = false,
    val showAdminConfirm: Boolean = false,
    val isLeaving: Boolean = false,
    val hasLeft: Boolean = false,
    // 好友备注与黑名单
    val showRemarkSheet: Boolean = false,
    val isSavingRemark: Boolean = false,
    val isBlocked: Boolean = false,
    val isUpdatingBlock: Boolean = false
)
