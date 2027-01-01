package com.juhao.murexide.repository

import com.juhao.murexide.data.BotSettingsFieldType
import com.juhao.murexide.data.BotUserSettingsItem
import com.juhao.murexide.data.GroupBotPermission
import com.juhao.murexide.data.GroupBotPermissionItem
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.bot.bot_stop
import com.juhao.murexide.proto.bot.bot_stop_send
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** 创建者视角下的机器人信息（来自 /v1/bot/bot-group-list + /v1/bot/console/my-bots）。 */
@Serializable
data class ManagedBot(
    val botId: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val introduction: String = "",
    val token: String = "",
    val link: String = "",
    val isPrivate: Boolean = false,
    val isStop: Boolean = false,
    val alwaysAgree: Boolean = false,
    val groupLimit: Boolean = false,
    val linkStop: Boolean = false,
    /** 0-url 订阅，1-wss 订阅 */
    val subscribeType: Int = 0,
    val settingJson: String = "",
    val headcount: Long = 0
)

/** 机器人管理接口（JSON），文档见 /api/v1/bot。 */
class BotRepository(
    private val client: OkHttpClient = NetworkClient.okHttpClient,
    baseUrl: String? = null
) {
    private val overrideBaseUrl = baseUrl
    private val baseUrl get() = overrideBaseUrl ?: NetworkClient.BASE_URL

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /** POST JSON 并校验 code == 1，返回响应根对象。 */
    private suspend fun postJson(token: String, path: String, body: JsonObject): Result<JsonObject> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl$path")
                    .post(json.encodeToString(JsonObject.serializer(), body).toRequestBody(jsonMediaType))
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                    val text = response.body.string()
                    if (text.isBlank()) return@use Result.failure(Exception("响应为空"))
                    val root = json.parseToJsonElement(text).jsonObject
                    val code = root["code"].asInt()
                    if (code == 1) {
                        Result.success(root)
                    } else {
                        Result.failure(Exception(root["msg"].asString().ifBlank { "请求失败 ($code)" }))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** 获取我创建的所有机器人。 */
    suspend fun getMyBots(token: String): Result<List<ManagedBot>> {
        val list = postJson(token, "/v1/bot/bot-group-list", JsonObject(emptyMap()))
            .map { root -> root.botsArray().map { it.jsonObject.toManagedBot() } }
            .getOrElse { return Result.failure(it) }

        // console/my-bots 额外返回 subscribeType / linkStop；失败不影响主流程
        val extra = postJson(token, "/v1/bot/console/my-bots", JsonObject(emptyMap()))
            .getOrNull()
            ?.botsArray()
            ?.associate { e ->
                val o = e.jsonObject
                o["botId"].asString() to o
            }
            .orEmpty()

        return Result.success(list.map { bot ->
            val o = extra[bot.botId] ?: return@map bot
            bot.copy(
                subscribeType = o["subscribeType"].asInt(),
                linkStop = o["linkStop"].asInt() == 1,
                link = o["link"].asString().ifBlank { bot.link },
                token = o["token"].asString().ifBlank { bot.token }
            )
        })
    }

    suspend fun getMyBot(token: String, botId: String): Result<ManagedBot> =
        getMyBots(token).mapCatching { bots ->
            bots.firstOrNull { it.botId == botId } ?: throw Exception("只有机器人创建者可以编辑")
        }

    /** 更改机器人信息：名称 / 简介 / 头像 / 公开或私有（可选附带自动进群与限制进群配置）。 */
    suspend fun editBot(
        token: String,
        botId: String,
        nickname: String,
        introduction: String,
        avatarUrl: String,
        isPrivate: Boolean,
        alwaysAgree: Boolean? = null,
        groupLimit: Boolean? = null
    ): Result<Unit> = postJson(token, "/v1/bot/web-edit-bot", buildJsonObject {
        put("nickname", nickname)
        put("introduction", introduction)
        put("avatarUrl", avatarUrl)
        put("botId", botId)
        put("private", if (isPrivate) 1 else 0)
        if (alwaysAgree != null) put("alwaysAgree", if (alwaysAgree) 1 else 0)
        if (groupLimit != null) put("groupLimit", if (groupLimit) 1 else 0)
    }).map { }

    /** 停用或启用机器人（/v1/bot/bot-stop，Protobuf；若网关要求 JSON 则自动回退）。 */
    suspend fun setBotStop(token: String, botId: String, stop: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            val protoResult = runCatching {
                val requestBody = bot_stop_send(
                    bot_id = botId,
                    operation = if (stop) 1L else 0L
                ).encode().toRequestBody("application/octet-stream".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/bot/bot-stop")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw Exception("HTTP error: ${response.code}")
                    }
                    val decoded = bot_stop.ADAPTER.decode(response.body.bytes())
                    if (decoded.status?.code == 1) {
                        Unit
                    } else {
                        throw Exception(decoded.status?.msg?.ifBlank { "切换机器人状态失败" } ?: "切换机器人状态失败")
                    }
                }
            }
            if (protoResult.isSuccess) return@withContext protoResult

            postJson(token, "/v1/bot/bot-stop", buildJsonObject {
                put("botId", botId)
                put("id", botId)
                put("operation", if (stop) 1 else 0)
                put("isStop", if (stop) 1 else 0)
            }).fold(
                onSuccess = { Result.success(Unit) },
                onFailure = { protoResult }
            )
        }

    /** 设置机器人是否自动同意进群（/v1/bot/edit-always-agree）。 */
    suspend fun setAlwaysAgree(token: String, botId: String, alwaysAgree: Boolean): Result<Unit> {
        val body = buildJsonObject {
            put("botId", botId)
            put("id", botId)
            put("alwaysAgree", if (alwaysAgree) 1 else 0)
        }
        val first = postJson(token, "/v1/bot/edit-always-agree", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/bot/always-agree", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    /** 设置机器人是否限制被邀请进群（/v1/bot/edit-group-limit）。 */
    suspend fun setGroupLimit(token: String, botId: String, groupLimit: Boolean): Result<Unit> {
        val body = buildJsonObject {
            put("botId", botId)
            put("id", botId)
            put("groupLimit", if (groupLimit) 1 else 0)
        }
        val first = postJson(token, "/v1/bot/edit-group-limit", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/bot/group-limit", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    /** 删除机器人（/v1/bot/delete-bot）。 */
    suspend fun deleteBot(token: String, botId: String): Result<Unit> {
        val body = buildJsonObject {
            put("botId", botId)
            put("id", botId)
        }
        val first = postJson(token, "/v1/bot/delete-bot", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/bot/del-bot", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    /** 设置消息订阅接口。subscribeType：0-url，1-wss。 */
    suspend fun editSubscribedLink(
        token: String,
        botId: String,
        link: String,
        subscribeType: Int
    ): Result<Unit> = postJson(token, "/v1/bot/edit-subscribed-link", buildJsonObject {
        put("botId", botId)
        put("link", link)
        put("subscribeType", subscribeType)
    }).map { }

    /** 更改机器人设置 JSON（JSON 数组字符串）。 */
    suspend fun editSettingJson(token: String, botId: String, settingJson: String): Result<Unit> =
        postJson(token, "/v1/bot/edit-setting-json", buildJsonObject {
            put("id", botId)
            put("settingJson", settingJson)
        }).map { }

    /** 重置机器人 token，返回新 token。 */
    suspend fun resetToken(token: String, botId: String): Result<String> =
        postJson(token, "/v1/bot/reset-bot-token", buildJsonObject { put("botId", botId) })
            .mapCatching { root ->
                root["data"]?.jsonObject?.get("token").asString().ifBlank {
                    throw Exception("未返回新 Token")
                }
            }

    /** 获取群内机器人权限设置（/v1/bot/group-permission-get）。 */
    suspend fun getGroupBotPermission(
        token: String,
        groupId: String,
        botId: String
    ): Result<GroupBotPermission> =
        postJson(token, "/v1/bot/group-permission-get", buildJsonObject {
            put("botId", botId)
            put("groupId", groupId)
        }).mapCatching { root ->
            val data = root["data"] as? JsonObject ?: JsonObject(emptyMap())
            val remoteItems = (data["permissions"] as? JsonArray)
                ?.mapNotNull { element -> (element as? JsonObject)?.toPermissionItem() }
                ?.filter { it.key.isNotBlank() }
                .orEmpty()
            val items = remoteItems.ifEmpty {
                GroupBotPermission.defaultItems.map { it.copy(enabled = data[it.key].asInt() == 1) }
            }
            GroupBotPermission(permissions = items)
        }

    /** 更改群内机器人权限（/v1/bot/group-permission-edit）。 */
    suspend fun editGroupBotPermission(
        token: String,
        groupId: String,
        botId: String,
        permission: GroupBotPermission
    ): Result<Unit> = postJson(token, "/v1/bot/group-permission-edit", buildJsonObject {
        put("groupId", groupId)
        put("botId", botId)
        put("permissions", buildJsonObject {
            permission.toPermissionMap().forEach { (key, enabled) -> put(key, enabled) }
        })
    }).map { }

    suspend fun removeFollower(token: String, botId: String, userId: String): Result<Unit> =
        postJson(token, "/v1/bot/remove-follower", buildJsonObject {
            put("botId", botId)
            put("userId", userId)
        }).map { }

    suspend fun removeGroup(token: String, botId: String, groupId: String): Result<Unit> =
        postJson(token, "/v1/bot/remove-group", buildJsonObject {
            put("botId", botId)
            put("groupId", groupId)
        }).map { }

    /** 获取群聊内机器人设置表单（/v1/bot/get-user-settings-json）。chatId 为会话（群聊）ID。 */
    suspend fun getUserSettingsJson(
        token: String,
        botId: String,
        chatId: String
    ): Result<List<BotUserSettingsItem>> =
        postJson(token, "/v1/bot/get-user-settings-json", buildJsonObject {
            put("botId", botId)
            put("chatId", chatId)
        }).mapCatching { root ->
            val settings = (root["data"] as? JsonObject)?.get("settingsJson")
            val array = when (settings) {
                null, JsonNull -> JsonArray(emptyList())
                is JsonArray -> settings
                is JsonPrimitive -> {
                    val content = settings.contentOrNull.orEmpty()
                    if (content.isBlank()) JsonArray(emptyList())
                    else Json.parseToJsonElement(content) as? JsonArray ?: error("机器人设置格式无效")
                }
                else -> error("机器人设置格式无效")
            }
            val items = array.map { (it as? JsonObject ?: error("机器人设置项格式无效")).toUserSettingsItem() }
            require(items.map { it.id }.distinct().size == items.size) { "机器人设置项 ID 重复" }
            items
        }

    suspend fun sendGroupSettingJson(
        token: String,
        botId: String,
        groupId: String,
        settingJson: String
    ): Result<Unit> = postJson(token, "/v1/bot/send-setting-json", buildJsonObject {
        put("id", botId)
        put("groupId", groupId)
        put("settingJson", settingJson)
    }).map { }

    private fun JsonObject.botsArray(): JsonArray =
        (this["data"] as? JsonObject)
            ?.let { it["list"] as? JsonObject }
            ?.let { it["bots"] as? JsonArray }
            ?: JsonArray(emptyList())

    private fun JsonObject.toManagedBot() = ManagedBot(
        botId = this["botId"].asString(),
        nickname = this["nickname"].asString(),
        avatarUrl = this["avatarUrl"].asString(),
        introduction = this["introduction"].asString(),
        token = this["token"].asString(),
        link = this["link"].asString(),
        isPrivate = this["private"].asInt() == 1,
        isStop = this["isStop"].asInt() == 1,
        alwaysAgree = this["alwaysAgree"].asInt() == 1,
        groupLimit = this["groupLimit"].asInt() == 1,
        linkStop = this["linkStop"].asInt() == 1,
        subscribeType = this["subscribeType"].asInt(),
        settingJson = this["settingJson"].asString(),
        headcount = (this["headcount"] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() } ?: 0L
    )
}

/** 兼容接口里数字/字符串混用（如 "0" 与 0）。 */
private fun JsonElement?.asInt(): Int {
    val p = this as? JsonPrimitive ?: return 0
    return p.intOrNull ?: p.contentOrNull?.toIntOrNull() ?: 0
}

private fun JsonElement?.asString(): String =
    (this as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonElement?.asBoolean(): Boolean {
    val p = this as? JsonPrimitive ?: return false
    return p.booleanOrNull ?: p.contentOrNull?.toBooleanStrictOrNull() ?: (p.intOrNull == 1)
}

private fun JsonObject.toPermissionItem() = GroupBotPermissionItem(
    key = this["key"].asString(),
    name = this["name"].asString(),
    description = this["description"].asString(),
    enabled = this["enabled"].asBoolean()
)

private fun JsonObject.toUserSettingsItem(): BotUserSettingsItem {
    val id = this["id"].asString()
    require(id.isNotBlank()) { "机器人设置项缺少 ID" }
    val type = BotSettingsFieldType.normalize(this["type"].asString(), (this["key"] as? JsonPrimitive)?.intOrNull)
    val propsValue = this["propsValue"] as? JsonObject
    val props = (this["props"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    fun property(key: String): String = propsValue?.get(key).asString().ifBlank {
        props.firstOrNull { it["type"].asString() == key }?.get("value").asString()
    }
    val options = property("options").split('#').map(String::trim).filter(String::isNotEmpty)
    val value = (this["value"] as? JsonPrimitive)?.contentOrNull ?: property("defaultValue")
    val selectedValue = this["selectValue"].asString()
    val selectedIndex = (this["selectIndex"] as? JsonPrimitive)?.intOrNull
    val statuses = this["selectStatus"] as? JsonArray

    return BotUserSettingsItem(
        id = id,
        type = type,
        title = property("label").ifBlank { this["title"].asString().ifBlank { id } },
        options = options,
        value = value,
        placeholder = property("placeholder"),
        selectIndex = selectedIndex?.let { if (it in options.indices) it else -1 }
            ?: options.indexOf(selectedValue.ifBlank { property("defaultValue") }),
        selectValue = selectedValue,
        selectStatus = options.indices.map { index -> statuses?.getOrNull(index).asBoolean() }
    )
}
