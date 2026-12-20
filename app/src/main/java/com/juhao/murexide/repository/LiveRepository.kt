package com.juhao.murexide.repository

import com.juhao.murexide.data.GroupLiveRoomsRequest
import com.juhao.murexide.data.LiveHangUpRequest
import com.juhao.murexide.data.LiveJoinRequest
import com.juhao.murexide.data.LiveRoomInfo
import com.juhao.murexide.data.LiveRoomInfoRequest
import com.juhao.murexide.data.LiveRoomInfoResponse
import com.juhao.murexide.data.LiveRoomItem
import com.juhao.murexide.data.LiveRoomsResponse
import com.juhao.murexide.data.LiveUserProfile
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class LiveRepository(
    private val profileRepository: ConversationDetailRepository = ConversationDetailRepository()
) {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun postBlocking(token: String, path: String, payload: String): JsonObject {
        require(token.isNotBlank()) { "未登录" }
        val request = Request.Builder()
            .url("$baseUrl$path")
            .header("token", token)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                val apiMessage = runCatching {
                    json.parseToJsonElement(text).jsonObject["msg"]?.jsonPrimitive?.content
                }.getOrNull()
                throw IllegalStateException(
                    apiMessage?.takeIf { it.isNotBlank() } ?: "HTTP error: ${response.code}"
                )
            }
            val root = json.parseToJsonElement(text).jsonObject
            val code = root["code"]?.let {
                runCatching { it.jsonPrimitive.int }.getOrNull()
            } ?: 0
            val message = root["msg"]?.let {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            }.orEmpty()
            if (code != 1) {
                throw IllegalStateException(message.ifBlank { "请求失败" })
            }
            return root
        }
    }

    private suspend fun <T> post(
        token: String,
        path: String,
        payload: String,
        decode: (JsonObject) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(decode(postBlocking(token, path, payload)))
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    suspend fun getGroupLiveRooms(token: String, groupId: String): Result<List<LiveRoomItem>> =
        post(
            token = token,
            path = "/v1/group/live-room",
            payload = json.encodeToString(
                GroupLiveRoomsRequest.serializer(),
                GroupLiveRoomsRequest(groupId = groupId)
            )
        ) { root ->
            json.decodeFromJsonElement(LiveRoomsResponse.serializer(), root)
                .data?.rooms.orEmpty()
        }

    suspend fun joinLiveRoom(token: String, roomId: String, chatId: String): Result<String> =
        post(
            token = token,
            path = "/v1/live/add",
            payload = json.encodeToString(
                LiveJoinRequest.serializer(),
                LiveJoinRequest(roomId = roomId, chatId = chatId)
            )
        ) { root ->
            val data = root["data"]?.jsonObject
            val joinToken = data?.get("joinToken")?.let {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            }?.takeIf { it.isNotBlank() } ?: data?.get("joinToken: ")?.let {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            }
            joinToken?.takeIf { it.isNotBlank() } ?: error("加入房间 token 为空")
        }

    suspend fun getLiveRoomInfo(token: String, roomId: String): Result<LiveRoomInfo> =
        post(
            token = token,
            path = "/v1/live/room-info",
            payload = json.encodeToString(
                LiveRoomInfoRequest.serializer(),
                LiveRoomInfoRequest(roomId = roomId)
            )
        ) { root ->
            json.decodeFromJsonElement(LiveRoomInfoResponse.serializer(), root)
                .data?.room ?: error("房间详情为空")
        }

    suspend fun hangUpLiveRoom(token: String, roomId: String): Result<Unit> =
        post(
            token = token,
            path = "/v1/live/hang_up",
            payload = json.encodeToString(
                LiveHangUpRequest.serializer(),
                LiveHangUpRequest(roomId = roomId)
            )
        ) { Unit }

    suspend fun getUserProfile(token: String, userId: String): Result<LiveUserProfile> {
        if (userId.isBlank()) return Result.failure(IllegalArgumentException("用户ID为空"))
        return profileRepository.getDetail(token, userId, 1).map { detail ->
            LiveUserProfile(
                userId = userId,
                name = detail.name,
                avatarUrl = detail.avatarUrl
            )
        }
    }
}
