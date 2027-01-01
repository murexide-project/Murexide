package com.juhao.murexide.repository

import com.juhao.murexide.data.BotItem
import com.juhao.murexide.data.BotMenuItem
import com.juhao.murexide.data.GroupBotBundle
import com.juhao.murexide.data.InstructionItem
import com.juhao.murexide.data.InstructionWebListResponse
import com.juhao.murexide.data.toInstructionItem
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.button_report
import com.juhao.murexide.proto.button_report_send
import com.juhao.murexide.proto.group.bot_list
import com.juhao.murexide.proto.group.bot_list_send
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class InstructionRepository {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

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

    /** 群聊：一次拿到群内机器人、指令及快捷菜单 (protobuf) */
    suspend fun getGroupBotBundle(
        token: String,
        groupId: String
    ): Result<GroupBotBundle> {
        return withContext(Dispatchers.IO) {
            try {
                val requestBody = bot_list_send(group_id = groupId)
                    .encode()
                    .toRequestBody("application/octet-stream".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/group/bot-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                    val result = bot_list.ADAPTER.decode(response.body.bytes())
                    if (result.status?.code != 1) {
                        return@withContext Result.failure(
                            Exception(result.status?.msg?.ifEmpty { "获取群机器人失败" } ?: "获取群机器人失败")
                        )
                    }

                    val bots = result.bot.map {
                        BotItem(
                            id = it.bot_id,
                            name = it.name,
                            avatarUrl = it.avatar_url,
                            introduction = it.introduction
                        )
                    }
                    val instructions = result.instruction.map {
                        InstructionItem(
                            id = it.id,
                            botId = it.bot_id,
                            name = it.name,
                            desc = it.desc,
                            type = it.type,
                            hintText = it.hint_text,
                            defaultText = it.default_text,
                            form = it.form,
                            botName = it.bot_name
                        )
                    }
                    val menus = result.menu.map {
                        BotMenuItem(
                            id = it.id,
                            botId = it.bot_id,
                            name = it.name,
                            content = it.content,
                            menuType = it.menu_type.takeIf { t -> t in 1..3 } ?: BotMenuItem.TYPE_NORMAL,
                            menuAction = it.menu_action.takeIf { a -> a > 0 } ?: BotMenuItem.ACTION_REPORT,
                            select = it.select,
                            createTime = it.create_time
                        )
                    }
                    Result.success(GroupBotBundle(bots = bots, instructions = instructions, menus = menus))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /** 兼容已有调用方：获取群机器人与指令列表 */
    suspend fun getGroupBots(
        token: String,
        groupId: String
    ): Result<Pair<List<BotItem>, List<InstructionItem>>> =
        getGroupBotBundle(token, groupId).map { it.bots to it.instructions }

    /** 机器人私聊与控制台：拿单个机器人的指令 (JSON web-list) */
    suspend fun getBotInstructions(
        token: String,
        botId: String,
        botName: String = ""
    ): Result<List<InstructionItem>> {
        return withContext(Dispatchers.IO) {
            try {
                val bodyJson = buildJsonObject { put("botId", botId) }
                val requestBody = json.encodeToString(JsonObject.serializer(), bodyJson).toRequestBody(jsonMediaType)

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/instruction/web-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                    val result = json.decodeFromString(
                        InstructionWebListResponse.serializer(),
                        response.body.string()
                    )
                    if (result.code != 1) {
                        return@withContext Result.failure(
                            Exception(result.msg.ifEmpty { "获取机器人指令失败" })
                        )
                    }
                    val instructions = (result.data?.list ?: emptyList())
                        .map { it.toInstructionItem(botName = botName) }
                    Result.success(instructions)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // ---------- 创建者视角：指令增删改排 (/v1/instruction/*) ----------

    suspend fun createInstruction(
        token: String,
        botId: String,
        name: String,
        desc: String,
        type: Int,
        hintText: String,
        defaultText: String,
        formJson: String
    ): Result<Unit> {
        val body = buildJsonObject {
            put("botId", botId)
            put("name", name)
            put("desc", desc)
            put("instructionType", type)
            put("type", type)
            put("hintText", hintText)
            put("defaultText", defaultText)
            put("customJson", formJson)
            put("form", formJson)
        }
        val first = postJson(token, "/v1/instruction/create", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/instruction/add", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    suspend fun editInstruction(
        token: String,
        id: Long,
        botId: String,
        name: String,
        desc: String,
        type: Int,
        hintText: String,
        defaultText: String,
        formJson: String
    ): Result<Unit> = postJson(token, "/v1/instruction/edit", buildJsonObject {
        put("id", id)
        put("commandId", id)
        put("botId", botId)
        put("name", name)
        put("desc", desc)
        put("instructionType", type)
        put("type", type)
        put("hintText", hintText)
        put("defaultText", defaultText)
        put("customJson", formJson)
        put("form", formJson)
    }).map { }

    suspend fun deleteInstruction(
        token: String,
        id: Long,
        botId: String
    ): Result<Unit> {
        val body = buildJsonObject {
            put("id", id)
            put("commandId", id)
            put("botId", botId)
        }
        val first = postJson(token, "/v1/instruction/delete", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/instruction/del", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    suspend fun sortInstructions(
        token: String,
        botId: String,
        orderedIds: List<Long>
    ): Result<Unit> = postJson(token, "/v1/instruction/sort", buildJsonObject {
        put("botId", botId)
        put("ids", buildJsonArray { orderedIds.forEach { add(it) } })
        put("sortIds", buildJsonArray { orderedIds.forEach { add(it) } })
    }).map { }

    // ---------- 机器人快捷菜单查询、触发与增删改 (/v1/menu/*) ----------

    suspend fun getBotMenus(
        token: String,
        botId: String
    ): Result<List<BotMenuItem>> {
        val body = buildJsonObject {
            put("botId", botId)
            put("id", botId)
        }
        val responseResult = postJson(token, "/v1/menu/list", body).fold(
            onSuccess = { Result.success(it) },
            onFailure = { firstErr ->
                postJson(token, "/v1/menu/web-list", body).fold(
                    onSuccess = { Result.success(it) },
                    onFailure = { Result.failure(firstErr) }
                )
            }
        )
        return responseResult.map { root ->
            val dataElement = root["data"]
            val array: JsonArray = when (dataElement) {
                is JsonArray -> dataElement
                is JsonObject -> {
                    (dataElement["list"] as? JsonArray)
                        ?: (dataElement["menus"] as? JsonArray)
                        ?: (dataElement["menu"] as? JsonArray)
                        ?: JsonArray(emptyList())
                }
                else -> JsonArray(emptyList())
            }
            array.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                obj.toBotMenuItem(fallbackBotId = botId)
            }
        }
    }

    suspend fun createBotMenu(
        token: String,
        botId: String,
        name: String,
        content: String,
        menuType: Int,
        menuAction: Int
    ): Result<Unit> {
        val body = buildJsonObject {
            put("botId", botId)
            put("name", name)
            put("content", content)
            put("menuType", menuType)
            put("type", menuType)
            put("menuAction", menuAction)
            put("actionType", menuAction)
        }
        val first = postJson(token, "/v1/menu/create", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/menu/add", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    suspend fun editBotMenu(
        token: String,
        id: Long,
        botId: String,
        name: String,
        content: String,
        menuType: Int,
        menuAction: Int
    ): Result<Unit> = postJson(token, "/v1/menu/edit", buildJsonObject {
        put("id", id)
        put("menuId", id)
        put("botId", botId)
        put("name", name)
        put("content", content)
        put("menuType", menuType)
        put("type", menuType)
        put("menuAction", menuAction)
        put("actionType", menuAction)
    }).map { }

    suspend fun deleteBotMenu(
        token: String,
        id: Long,
        botId: String
    ): Result<Unit> {
        val body = buildJsonObject {
            put("id", id)
            put("menuId", id)
            put("botId", botId)
        }
        val first = postJson(token, "/v1/menu/delete", body)
        if (first.isSuccess) return Result.success(Unit)
        return postJson(token, "/v1/menu/del", body).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { first.map { } }
        )
    }

    /** 触发快捷菜单点击或切换事件上报 */
    suspend fun reportBotMenuAction(
        token: String,
        chatId: String,
        chatType: Int,
        menu: BotMenuItem,
        value: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val jsonBody = buildJsonObject {
            put("id", menu.id)
            put("menuId", menu.id)
            put("botId", menu.botId)
            put("chatId", chatId)
            put("chatType", chatType)
            put("menuType", menu.menuType)
            put("menuAction", menu.menuAction)
            put("value", value)
            put("select", value)
        }
        val reportRes = postJson(token, "/v1/menu/report", jsonBody)
        if (reportRes.isSuccess) return@withContext Result.success(Unit)

        val actionRes = postJson(token, "/v1/menu/action", jsonBody)
        if (actionRes.isSuccess) return@withContext Result.success(Unit)

        // 回退至通用按钮事件上报协议
        try {
            val proto = button_report_send(
                msg_id = "menu_${menu.id}",
                chat_type = chatType.toLong(),
                chat_id = chatId,
                sender_id = menu.botId.ifBlank { chatId },
                button_value = value.ifBlank { menu.content.ifBlank { menu.name } }
            ).encode().toRequestBody("application/octet-stream".toMediaType())

            val req = Request.Builder()
                .url("$baseUrl/v1/msg/button-report")
                .post(proto)
                .header("token", token)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use reportRes.map { }
                }
                val decoded = button_report.ADAPTER.decode(resp.body.bytes())
                if (decoded.status?.code == 1) Result.success(Unit) else reportRes.map { }
            }
        } catch (_: Exception) {
            reportRes.map { }
        }
    }
}

private fun JsonElement?.asInt(): Int {
    val p = this as? JsonPrimitive ?: return 0
    return p.intOrNull ?: p.contentOrNull?.toIntOrNull() ?: 0
}

private fun JsonElement?.asLong(): Long {
    val p = this as? JsonPrimitive ?: return 0L
    return p.longOrNull ?: p.contentOrNull?.toLongOrNull() ?: 0L
}

private fun JsonElement?.asString(): String =
    (this as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.toBotMenuItem(fallbackBotId: String): BotMenuItem? {
    val id = this["id"].asLong().takeIf { it != 0L } ?: this["menuId"].asLong()
    val name = this["name"].asString()
    if (id == 0L && name.isBlank()) return null
    val rawType = this["menuType"].asInt().takeIf { it > 0 } ?: this["type"].asInt()
    val rawAction = this["menuAction"].asInt().takeIf { it > 0 } ?: this["actionType"].asInt()
    return BotMenuItem(
        id = id,
        botId = this["botId"].asString().ifBlank { fallbackBotId },
        name = name,
        content = this["content"].asString().ifBlank { this["value"].asString() },
        menuType = rawType.takeIf { it in 1..3 } ?: BotMenuItem.TYPE_NORMAL,
        menuAction = rawAction.takeIf { it > 0 } ?: BotMenuItem.ACTION_REPORT,
        select = this["select"].asString(),
        createTime = this["createTime"].asLong()
    )
}
