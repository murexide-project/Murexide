package com.juhao.murexide.repository

import com.juhao.murexide.data.GroupMember
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.group.list_member
import com.juhao.murexide.proto.group.list_member_send
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * 群成员相关操作
 */
class GroupMemberRepository {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listMembers(
        token: String,
        groupId: String,
        page: Int = 1,
        size: Int = 50,
        keywords: String = ""
    ): Result<List<GroupMember>> = withContext(Dispatchers.IO) {
        try {
            val body = list_member_send(
                data_ = list_member_send.Data(size = size, page = page),
                group_id = groupId,
                keywords = keywords
            ).encode()

            val request = Request.Builder()
                .url("$baseUrl/v1/group/list-member")
                .post(body.toRequestBody("application/octet-stream".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val result = list_member.ADAPTER.decode(response.body.bytes())
                if (result.status?.code != 1) {
                    return@use Result.failure(Exception(result.status?.msg ?: "加载失败"))
                }
                val members = result.user.mapNotNull { u ->
                    val info = u.user_info ?: return@mapNotNull null
                    GroupMember(
                        userId = info.user_id,
                        name = info.name,
                        avatarUrl = info.avatar_url,
                        permissionLevel = u.permission_level,
                        isVip = info.is_vip == 1,
                        isGag = u.is_gag == 1,
                        gagTime = u.gag_time
                    )
                }
                LocalCache.currentAccountId()?.let { accountId ->
                    val scope = "$groupId:$page"
                    if (page == 1) {
                        LocalCache.deletePayloadsByScopePrefix(
                            accountId,
                            LocalCache.KIND_MEMBERS,
                            "$groupId:%"
                        )
                    }
                    LocalCache.putPayload(
                        accountId = accountId,
                        kind = LocalCache.KIND_MEMBERS,
                        scope = scope,
                        payload = json.encodeToString(ListSerializer(GroupMember.serializer()), members),
                        ttlMs = 5 * 60_000L
                    )
                }
                Result.success(members)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCachedMembers(groupId: String, page: Int): List<GroupMember>? {
        val accountId = LocalCache.currentAccountId() ?: return null
        val cached = LocalCache.getPayload(accountId, LocalCache.KIND_MEMBERS, "$groupId:$page")
            ?: return null
        return runCatching {
            json.decodeFromString(ListSerializer(GroupMember.serializer()), cached.payload)
        }.getOrNull()
    }
}

class GroupRepository {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL


    suspend fun removeMember(
        token: String,
        groupId: String,
        userId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("userId", userId)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/remove-member")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }


    suspend fun gagMember(
        token: String,
        groupId: String,
        userId: String,
        gag: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("userId", userId)
                put("gag", gag)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/gag-member")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 移除群聊内机器人（/v1/group/remove-bot，群主/管理员可用）。 */
    suspend fun removeBot(
        token: String,
        groupId: String,
        botId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("botId", botId)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/remove-bot")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    
/** 设置消息类型限制（/v1/group/msg-type-limit，群主/管理员可用）。type 为逗号分隔字符串，如 "1,2,3"。 */
    suspend fun setMsgTypeLimit(
        token: String,
        groupId: String,
        type: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("type", type)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/msg-type-limit")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 设置群口令（/v1/group/edit-group-keyword，需 vip 且为群主）。 */
    suspend fun editGroupKeyword(
        token: String,
        groupId: String,
        keyword: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("keyword", keyword)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/edit-group-keyword")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 设置禁止群成员上传到群云盘（/v1/group/edit-stop-member-upload-group-file，需群主）。 */
    suspend fun setStopMemberUploadGroupFile(
        token: String,
        groupId: String,
        stop: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("stopMemberUploadGroupFile", if (stop) 1 else 0)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/edit-stop-member-upload-group-file")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setAdmin(
        token: String,
        groupId: String,
        userId: String,
        isAdmin: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject().apply {
                put("groupId", groupId)
                put("userId", userId)
                put("userLevel", if (isAdmin) 2 else 0)
            }

            val request = Request.Builder()
                .url("$baseUrl/v1/group/manage-setting")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }
                val resp = JSONObject(response.body.string())
                if (resp.optInt("code") != 1) {
                    return@use Result.failure(Exception(resp.optString("msg", "操作失败")))
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 全员禁言开关（群主/管理员可用）。 */
    suspend fun setGroupGagAll(
        token: String,
        groupId: String,
        gagAll: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val primaryBody = JSONObject().apply {
            put("groupId", groupId)
            put("gag", if (gagAll) -1 else 0)
        }.toString()
        val firstAttempt = postGroupJsonWithFallback(
            token = token,
            body = primaryBody,
            paths = listOf("/v1/group/gag", "/v1/group/gag-all"),
            fallbackError = "设置全员禁言失败"
        )
        if (firstAttempt.isSuccess || !gagAll) return@withContext firstAttempt
        val altBody = JSONObject().apply {
            put("groupId", groupId)
            put("gag", 1)
        }.toString()
        postGroupJsonWithFallback(
            token = token,
            body = altBody,
            paths = listOf("/v1/group/gag", "/v1/group/gag-all"),
            fallbackError = "设置全员禁言失败"
        )
    }

    /** 设置群消息自动销毁时长（秒，0 为关闭，群主可用）。 */
    suspend fun setAutoDeleteMessage(
        token: String,
        groupId: String,
        seconds: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("groupId", groupId)
            put("autoDeleteMessage", seconds)
        }.toString()
        postGroupJsonWithFallback(
            token = token,
            body = body,
            paths = listOf("/v1/group/edit-auto-delete-message", "/v1/group/auto-delete-message"),
            fallbackError = "设置自动销毁失败"
        )
    }

    /** 设置是否加入群推荐（群主可用）。 */
    suspend fun setGroupRecommendation(
        token: String,
        groupId: String,
        recommend: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val flag = if (recommend) 1 else 0
        val body = JSONObject().apply {
            put("groupId", groupId)
            put("recommend", flag)
            put("recommandation", flag)
        }.toString()
        postGroupJsonWithFallback(
            token = token,
            body = body,
            paths = listOf("/v1/group/edit-recommend", "/v1/group/recommend"),
            fallbackError = "修改群推荐状态失败"
        )
    }

    /** 转让群主身份（仅群主可用）。 */
    suspend fun transferGroupOwner(
        token: String,
        groupId: String,
        newOwnerUserId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("groupId", groupId)
            put("userId", newOwnerUserId)
            put("ownerId", newOwnerUserId)
        }.toString()
        postGroupJsonWithFallback(
            token = token,
            body = body,
            paths = listOf("/v1/group/transfer-owner", "/v1/group/change-owner"),
            fallbackError = "转让群主失败"
        )
    }

    /** 解散群聊（仅群主可用）。 */
    suspend fun dismissGroup(
        token: String,
        groupId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("groupId", groupId)
        }.toString()
        postGroupJsonWithFallback(
            token = token,
            body = body,
            paths = listOf("/v1/group/dismiss-group", "/v1/group/dissolve-group", "/v1/group/delete-group"),
            fallbackError = "解散群聊失败"
        )
    }

    private fun postGroupJsonWithFallback(
        token: String,
        body: String,
        paths: List<String>,
        fallbackError: String
    ): Result<Unit> {
        var lastError: Exception? = null
        for (path in paths) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl$path")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 404 || response.code == 405) {
                        lastError = Exception("HTTP ${response.code}")
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastError = Exception("HTTP error: ${response.code}")
                        return@use
                    }
                    val resp = JSONObject(response.body.string())
                    if (resp.optInt("code") == 1) {
                        return Result.success(Unit)
                    } else {
                        lastError = Exception(resp.optString("msg").ifBlank { fallbackError })
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return Result.failure(lastError ?: Exception(fallbackError))
    }
}

