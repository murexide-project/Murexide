package com.juhao.murexide.data

import kotlinx.serialization.Serializable

@Serializable
data class GroupLiveRoomsRequest(
    val groupId: String
)

@Serializable
data class LiveRoomsResponse(
    val code: Int = 0,
    val data: LiveRoomsData? = null,
    val msg: String = ""
)

@Serializable
data class LiveRoomsData(
    val rooms: List<LiveRoomItem> = emptyList()
)

@Serializable
data class LiveRoomItem(
    val userId: String = "",
    val roomId: String = "",
    val chatId: String = "",
    val title: String = "",
    val chatType: Int = 0,
    val status: Int = 0,
    val createBy: String = "",
    val createTime: Long = 0L,
    val nickname: String = "",
    val count: Int = 0,
    val avatarUrl: String = ""
)

@Serializable
data class LiveJoinRequest(
    val roomId: String,
    val chatId: String
)

@Serializable
data class LiveRoomInfoRequest(
    val roomId: String
)

@Serializable
data class LiveRoomInfoResponse(
    val code: Int = 0,
    val data: LiveRoomInfoData? = null,
    val msg: String = ""
)

@Serializable
data class LiveRoomInfoData(
    val room: LiveRoomInfo? = null
)

@Serializable
data class LiveRoomInfo(
    val id: Long = 0L,
    val userId: String = "",
    val roomId: String = "",
    val recvIds: String = "",
    val chatId: String = "",
    val title: String = "",
    val chatType: Int = 0,
    val status: Int = 0,
    val duration: Long = 0L,
    val typ: Int = 0,
    val createBy: String = "",
    val createTime: Long = 0L,
    val updateBy: String = "",
    val updateTime: Long = 0L
)

@Serializable
data class LiveHangUpRequest(
    val roomId: String
)

@Serializable
data class LiveCloseRequest(
    val roomId: String
)

@Serializable
data class LiveTitleEditRequest(
    val roomId: String,
    val title: String
)

@Serializable
data class LiveStreamInfoRequest(
    val roomId: String
)

@Serializable
data class LiveStreamInfoResponse(
    val code: Int = 0,
    val data: LiveStreamInfoData? = null,
    val msg: String = ""
)

@Serializable
data class LiveStreamInfoData(
    val streamKey: String = "",
    val url: String = ""
)

data class LiveStreamInfo(
    val streamKey: String = "",
    val url: String = ""
)

data class LiveUserProfile(
    val userId: String = "",
    val name: String = "",
    val avatarUrl: String = ""
)
