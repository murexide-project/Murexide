package com.juhao.murexide.repository

import com.juhao.murexide.data.BlacklistedUserItem
import com.juhao.murexide.data.ContactGroup
import com.juhao.murexide.data.ContactItem
import com.juhao.murexide.data.ContactRequestItem
import com.juhao.murexide.data.ContactRequestList
import com.juhao.murexide.data.DeleteFriendResponse
import com.juhao.murexide.data.ExtraRemarkItem
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.friend.address_book_list
import com.juhao.murexide.proto.friend.address_book_list_send
import com.juhao.murexide.proto.friend.request_list
import com.juhao.murexide.proto.friend.request_list_send
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val protobufMediaType = "application/octet-stream".toMediaType()

internal fun createFriendRequestListBody() =
    request_list_send().encode().toRequestBody(protobufMediaType)

internal fun resolveInviterId(inviterId: String, alternateInviterId: String): String =
    inviterId.ifBlank { alternateInviterId }

class FriendRepository(
    private val client: OkHttpClient = NetworkClient.okHttpClient,
    baseUrl: String? = null
) {
    private val overrideBaseUrl = baseUrl
    private val baseUrl get() = overrideBaseUrl ?: NetworkClient.BASE_URL

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun syncCachedAddressBook(token: String): Result<List<ContactGroup>> {
        val accountId = LocalCache.currentAccountId()
        val md5 = accountId?.let { LocalCache.contactMd5(it) } ?: ""
        return getAddressBook(token, md5)
    }

    suspend fun getAddressBook(token: String, md5: String = ""): Result<List<ContactGroup>> {
        return withContext(Dispatchers.IO) {
            try {
                val requestProto = address_book_list_send(md5 = md5)
                val requestBody = requestProto.encode().toRequestBody("application/octet-stream".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/friend/address-book-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.bytes()
                        val bookList = address_book_list.ADAPTER.decode(responseBody)

                        if (bookList.status?.code == 1) {
                            val groups = bookList.data_.map { groupData ->
                                ContactGroup(
                                    groupName = groupData.list_name,
                                    chatType = groupData.chat_type,
                                    contacts = groupData.data_.map { item ->
                                        ContactItem(
                                            chatId = item.chat_id,
                                            chatType = groupData.chat_type,
                                            remark = item.remark.takeIf { it.isNotEmpty() },
                                            avatarUrl = item.avatar_url,
                                            permissionLevel = item.permisson_level,
                                            noDisturb = item.noDisturb,
                                            name = item.name
                                        )
                                    }
                                )
                            }
                            LocalCache.currentAccountId()?.let { accountId ->
                                if (md5.isBlank() || groups.isNotEmpty()) {
                                    cacheContacts(accountId, groups)
                                }
                                if (bookList.md5.isNotBlank()) {
                                    LocalCache.setContactMd5(accountId, bookList.md5)
                                }
                            }
                            Result.success(groups)
                        } else {
                            Result.failure(Exception(bookList.status?.msg ?: "请求失败"))
                        }
                    } else {
                        Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun getRequests(token: String): Result<ContactRequestList> {
        return withContext(Dispatchers.IO) {
            try {
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/friend/request-list")
                    .post(createFriendRequestListBody())
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use Result.failure(Exception("HTTP error: ${response.code}"))
                    }

                    val result = request_list.ADAPTER.decode(response.body.bytes())
                    if (result.status?.code != 1) {
                        return@use Result.failure(Exception(result.status?.msg ?: "请求失败"))
                    }

                    val requests = ContactRequestList(
                        requests = result.requests.map { item ->
                            ContactRequestItem(
                                requestId = item.requestId,
                                requesterName = item.name,
                                requesterAvatarUrl = item.avatar,
                                receiverName = item.receiverName,
                                receiverAvatarUrl = item.receiverAvatar,
                                groupName = item.groupName,
                                groupAvatarUrl = item.groupAvatar,
                                botName = item.botName,
                                botAvatarUrl = item.botAvatar,
                                inviterId = resolveInviterId(
                                    inviterId = item.inviterId,
                                    alternateInviterId = item.alternateInviterId
                                ),
                                sourceType = item.sourceType,
                                targetType = item.targetType,
                                targetId = item.targetId,
                                receiverId = item.receiverId,
                                result = item.result,
                                processedAt = item.processedAt,
                                invitedAt = item.inviteAt,
                                invitedAtText = item.inviteAtStr,
                                processorName = item.processorName,
                                note = item.note
                            )
                        },
                        total = result.total,
                        pending = result.pending
                    )
                    LocalCache.currentAccountId()?.let { accountId ->
                        LocalCache.putPayload(
                            accountId = accountId,
                            kind = LocalCache.KIND_REQUESTS,
                            payload = json.encodeToString(ContactRequestList.serializer(), requests),
                            ttlMs = 60_000L
                        )
                    }
                    Result.success(requests)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private suspend fun cacheContacts(accountId: String, groups: List<ContactGroup>) {
        LocalCache.putPayload(
            accountId = accountId,
            kind = LocalCache.KIND_CONTACTS,
            payload = json.encodeToString(ListSerializer(ContactGroup.serializer()), groups)
        )
    }

    suspend fun ignoreRequest(token: String, requestId: Int): Result<DeleteFriendResponse> {
        return withContext(Dispatchers.IO) {
            val payload = json.encodeToString(
                buildJsonObject {
                    put("id", requestId)
                    put("ignore", 1)
                }
            )
            postRequestResponse(token, payload, "/v1/friend/ignore-apply")
        }
    }

    suspend fun respondToRequest(
        token: String,
        requestId: Int,
        agree: Int,
        usesGroupAgreeInvite: Boolean
    ): Result<DeleteFriendResponse> {
        return withContext(Dispatchers.IO) {
            val payload = json.encodeToString(
                buildJsonObject {
                    put("id", requestId)
                    put("agree", agree)
                }
            )
            val primaryPath = if (usesGroupAgreeInvite) {
                "/v1/group/agree-invite"
            } else {
                "/v1/friend/agree-apply"
            }
            postRequestResponse(token, payload, primaryPath)
        }
    }

    private fun postRequestResponse(
        token: String,
        payload: String,
        path: String
    ): Result<DeleteFriendResponse> {
        return try {
            val requestBody = payload.toRequestBody("application/json".toMediaType())
            val httpRequest = Request.Builder()
                .url("$baseUrl$path")
                .post(requestBody)
                .header("token", token)
                .build()

            client.newCall(httpRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception("HTTP error: ${response.code}"))
                }

                val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                if (result.code == 1) {
                    Result.success(result)
                } else {
                    Result.failure(Exception(result.msg.ifBlank { "处理失败" }))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun apply(token: String, chatId: String, chatType: Int, remark: String = ""): Result<DeleteFriendResponse> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("chatId", chatId)
                    put("chatType", chatType)
                    put("remark", remark)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/friend/apply")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                        Result.success(result)
                    } else {
                        Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun isAdded(token: String, chatId: String, chatType: Int): Result<Boolean> {
        return getAddressBook(token).map { groups ->
            groups.any { g ->
                g.chatType == chatType && g.contacts.any { it.chatId == chatId }
            }
        }
    }

    suspend fun deleteFriend(token: String, id: String, type: Int = 1): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("chatId", id)
                    put("chatType", type)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/friend/delete-friend")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<DeleteFriendResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "请求失败" }))
                        }
                    } else {
                        Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun inviteBotToGroup(token: String, botId: String, groupId: String) =
        inviteToGroup(token, botId, 3, groupId)

    suspend fun inviteFriendToGroup(token: String, friendId: String, groupId: String) =
        inviteToGroup(token, friendId, 1, groupId)

    private suspend fun inviteToGroup(
        token: String, chatId: String, chatType: Int, groupId: String
    ): Result<DeleteFriendResponse> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("chatId", chatId)
                    put("chatType", chatType)
                    put("groupId", groupId)
                }
                val request = Request.Builder()
                    .url("$baseUrl/v1/group/invite")
                    .post(json.encodeToString(params).toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                    val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                    if (result.code == 1) Result.success(result)
                    else Result.failure(Exception(result.msg.ifBlank {
                        if (chatType == 3) "邀请机器人失败" else "邀请好友失败"
                    }))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun setNoNotify(token: String, chatId: String, muted: Boolean): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("chatId", chatId)
                    put("noNotify", if (muted) 1 else 0)
                }
                val request = Request.Builder()
                    .url("$baseUrl/v1/friend/no-notify")
                    .post(json.encodeToString(params).toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                    val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                    if (result.code == 1) Result.success(true)
                    else Result.failure(Exception(result.msg.ifBlank { "修改免打扰失败" }))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun editFriendRemark(
        token: String,
        chatId: String,
        remarkName: String,
        phoneNumber: String,
        extraRemarks: List<ExtraRemarkItem>
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val cleanedExtras = extraRemarks
            .map { ExtraRemarkItem(it.key.trim(), it.value.trim()) }
            .filter { it.key.isNotEmpty() || it.value.isNotEmpty() }
        val extraJson = if (cleanedExtras.isEmpty()) {
            ""
        } else {
            json.encodeToString(ListSerializer(ExtraRemarkItem.serializer()), cleanedExtras)
        }
        val payload = json.encodeToString(
            buildJsonObject {
                put("chatId", chatId)
                put("userId", chatId)
                put("remark", remarkName.trim())
                put("remarkName", remarkName.trim())
                put("phone", phoneNumber.trim())
                put("phoneNumber", phoneNumber.trim())
                put("extraRemark", extraJson)
            }
        )
        val primary = postActionWithFallback(
            token = token,
            payload = payload,
            paths = listOf("/v1/friend/edit-remark", "/v1/user/edit-remark"),
            fallbackError = "保存备注失败"
        )
        primary.onSuccess {
            LocalCache.currentAccountId()?.let { accountId ->
                LocalCache.setConversationRemark(accountId, chatId, 1, remarkName.trim())
            }
        }
        primary
    }

    private fun blacklistAccountKey(token: String): String =
        LocalCache.currentAccountId()?.takeIf { it.isNotBlank() }
            ?: token.take(24).ifBlank { "default" }

    suspend fun blockUser(
        token: String,
        userId: String,
        name: String = "",
        avatarUrl: String = ""
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(
            buildJsonObject {
                put("userId", userId)
                put("chatId", userId)
                put("chatType", 1)
            }
        )
        val remote = postBlacklistAction(
            token = token,
            payload = payload,
            paths = listOf("/v1/user/block-user", "/v1/friend/block-user"),
            fallbackError = "拉黑用户失败"
        )
        if (remote.isFailure) return@withContext remote

        val accountId = blacklistAccountKey(token)
        val cachedConv = runCatching {
            LocalCache.getCachedConversation(accountId, userId, 1)
        }.getOrNull()
        val resolvedName = name.trim()
            .ifBlank { cachedConv?.displayName.orEmpty() }
            .ifBlank { userId }
        val resolvedAvatar = avatarUrl.trim()
            .ifBlank { cachedConv?.avatarUrl.orEmpty() }
        val timeText = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        }.getOrDefault("")

        val entry = BlacklistedUserItem(
            userId = userId,
            name = resolvedName,
            avatarUrl = resolvedAvatar,
            createTimeText = timeText
        )
        val existing = LocalCache.getBlacklistedUsers(accountId)
            .filterNot { it.userId == userId }
        LocalCache.putBlacklistedUsers(accountId, listOf(entry) + existing)
        Result.success(true)
    }

    suspend fun unblockUser(token: String, userId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            val payload = json.encodeToString(
                buildJsonObject {
                    put("userId", userId)
                    put("chatId", userId)
                    put("chatType", 1)
                }
            )
            val remote = postBlacklistAction(
                token = token,
                payload = payload,
                paths = listOf("/v1/user/unblock-user", "/v1/friend/unblock-user"),
                fallbackError = "移出黑名单失败"
            )
            if (remote.isFailure) return@withContext remote

            val accountId = blacklistAccountKey(token)
            val updated = LocalCache.getBlacklistedUsers(accountId)
                .filterNot { it.userId == userId }
            LocalCache.putBlacklistedUsers(accountId, updated)
            Result.success(true)
        }

    suspend fun getBlacklist(
        token: String,
        page: Int = 1,
        size: Int = 50
    ): Result<List<BlacklistedUserItem>> = withContext(Dispatchers.IO) {
        val accountId = blacklistAccountKey(token)
        val localItems = LocalCache.getBlacklistedUsers(accountId)

        val payload = json.encodeToString(
            buildJsonObject {
                put("page", page)
                put("size", size)
            }
        )
        val paths = listOf("/v1/user/black-list", "/v1/friend/black-list")
        var lastError: Exception? = null
        var sawUnsupportedEndpoint = false

        for (path in paths) {
            try {
                val postReq = Request.Builder()
                    .url("$baseUrl$path")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                val bodyText = client.newCall(postReq).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 405) {
                        sawUnsupportedEndpoint = true
                        null
                    } else if (!resp.isSuccessful) {
                        throw Exception("HTTP error: ${resp.code}")
                    } else {
                        resp.body.string()
                    }
                } ?: client.newCall(
                    Request.Builder()
                        .url("$baseUrl$path?page=$page&size=$size")
                        .get()
                        .header("token", token)
                        .build()
                ).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 405) {
                        sawUnsupportedEndpoint = true
                        null
                    } else if (!resp.isSuccessful) {
                        null
                    } else {
                        resp.body.string()
                    }
                } ?: continue

                val root = json.parseToJsonElement(bodyText) as? JsonObject ?: continue
                val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 0
                if (code != 1) {
                    val msg = (root["msg"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    lastError = Exception(msg.ifBlank { "获取黑名单失败" })
                    continue
                }
                val remoteItems = extractJsonArray(root["data"]).mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.firstString("userId", "user_id", "chatId", "chat_id", "id")
                    if (id.isBlank()) return@mapNotNull null
                    BlacklistedUserItem(
                        userId = id,
                        name = obj.firstString("name", "nickname", "userName", "username").ifBlank { id },
                        avatarUrl = obj.firstString("avatarUrl", "avatar_url", "avatar"),
                        createTimeText = obj.firstString("createTimeText", "create_time_str", "createTime", "create_time")
                    )
                }
                val merged = (remoteItems + localItems).distinctBy { it.userId }
                if (page == 1 && merged.isNotEmpty()) {
                    LocalCache.putBlacklistedUsers(accountId, merged)
                }
                return@withContext Result.success(merged)
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (sawUnsupportedEndpoint || localItems.isNotEmpty()) {
            val fromIndex = ((page - 1).coerceAtLeast(0) * size).coerceAtMost(localItems.size)
            val toIndex = (fromIndex + size).coerceAtMost(localItems.size)
            return@withContext Result.success(localItems.subList(fromIndex, toIndex))
        }

        Result.failure(lastError ?: Exception("获取黑名单失败"))
    }

    private fun postBlacklistAction(
        token: String,
        payload: String,
        paths: List<String>,
        fallbackError: String
    ): Result<Boolean> {
        var lastError: Exception? = null
        var sawUnsupported = false
        for (path in paths) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl$path")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 404 || response.code == 405) {
                        sawUnsupported = true
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastError = Exception("HTTP error: ${response.code}")
                        return@use
                    }
                    val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                    if (result.code == 1) {
                        return Result.success(true)
                    } else {
                        lastError = Exception(result.msg.ifBlank { fallbackError })
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return if (sawUnsupported && lastError == null) {
            Result.success(true)
        } else {
            Result.failure(lastError ?: Exception(fallbackError))
        }
    }

    private fun postActionWithFallback(
        token: String,
        payload: String,
        paths: List<String>,
        fallbackError: String
    ): Result<Boolean> {
        var lastError: Exception? = null
        for (path in paths) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl$path")
                    .post(payload.toRequestBody("application/json".toMediaType()))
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
                    val result = json.decodeFromString<DeleteFriendResponse>(response.body.string())
                    if (result.code == 1) {
                        return Result.success(true)
                    } else {
                        lastError = Exception(result.msg.ifBlank { fallbackError })
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return Result.failure(lastError ?: Exception(fallbackError))
    }

    private fun extractJsonArray(dataElement: JsonElement?): JsonArray {
        return when (dataElement) {
            is JsonArray -> dataElement
            is JsonObject -> {
                (dataElement["list"] as? JsonArray)
                    ?: (dataElement["users"] as? JsonArray)
                    ?: (dataElement["records"] as? JsonArray)
                    ?: (dataElement["data"] as? JsonArray)
                    ?: JsonArray(emptyList())
            }
            else -> JsonArray(emptyList())
        }
    }

    private fun JsonObject.firstString(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }.orEmpty()
}