package com.juhao.murexide.repository

import com.juhao.murexide.data.*
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.proto.user.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AuthRepository {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true }

    private fun httpError(response: Response, fallback: String): Exception {
        val responseBody = response.body.string().trim()
        val apiMessage = runCatching {
            json.parseToJsonElement(responseBody)
                .jsonObject["msg"]
                ?.jsonPrimitive
                ?.content
        }.getOrNull()?.takeIf { it.isNotBlank() }
        val plainMessage = responseBody.takeIf {
            it.isNotBlank() &&
                it.length <= 200 &&
                !it.startsWith("{") &&
                !it.startsWith("<")
        }

        return Exception(apiMessage ?: plainMessage ?: "$fallback（HTTP ${response.code}）")
    }

    suspend fun login(email: String, password: String, deviceId: String): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val loginRequest = LoginRequest(
                    email = email,
                    password = password,
                    deviceId = deviceId,
                    platform = "android"
                )
                
                val jsonBody = json.encodeToString(LoginRequest.serializer(), loginRequest)
                val requestBody = jsonBody.toRequestBody("application/json".toMediaType())
                
                val request = Request.Builder()
                    .url("$baseUrl/v1/user/email-login")
                    .post(requestBody)
                    .build()
                
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val loginResponse = json.decodeFromString(LoginResponse.serializer(),
                            responseBody
                        )
                        
                        if (loginResponse.code == 1 && loginResponse.data != null) {
                            Result.success(loginResponse.data.token)
                        } else {
                            Result.failure(Exception(loginResponse.msg))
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

    /** 获取人机验证图片 */
    suspend fun getCaptcha(): Result<CaptchaData> {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/v1/user/captcha")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val captchaResponse = json.decodeFromString(
                            CaptchaResponse.serializer(),
                            response.body.string()
                        )
                        if (captchaResponse.code == 1 && captchaResponse.data != null) {
                            Result.success(captchaResponse.data)
                        } else {
                            Result.failure(Exception(captchaResponse.msg.ifBlank { "获取验证码图片失败" }))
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

    /** 获取短信验证码（需先通过人机验证） */
    suspend fun sendSmsCode(
        mobile: String,
        captchaCode: String,
        captchaId: String
    ): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val verificationRequest = VerificationCodeRequest(
                    mobile = mobile,
                    code = captchaCode,
                    id = captchaId,
                    platform = "android"
                )

                val jsonBody = json.encodeToString(
                    VerificationCodeRequest.serializer(),
                    verificationRequest
                )
                val requestBody = jsonBody.toRequestBody("application/json".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/verification/get-verification-code")
                    .post(requestBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val baseResponse = json.decodeFromString(
                            BaseResponse.serializer(),
                            response.body.string()
                        )
                        if (baseResponse.code == 1) {
                            Result.success(Unit)
                        } else {
                            Result.failure(Exception(baseResponse.msg.ifBlank { "发送验证码失败" }))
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

    /** 短信验证码登录 */
    suspend fun phoneLogin(
        mobile: String,
        smsCode: String,
        deviceId: String
    ): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val phoneLoginRequest = PhoneLoginRequest(
                    mobile = mobile,
                    captcha = smsCode,
                    deviceId = deviceId,
                    platform = "android"
                )

                val jsonBody = json.encodeToString(
                    PhoneLoginRequest.serializer(),
                    phoneLoginRequest
                )
                val requestBody = jsonBody.toRequestBody("application/json".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/user/verification-login")
                    .post(requestBody)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val loginResponse = json.decodeFromString(
                            LoginResponse.serializer(),
                            response.body.string()
                        )
                        if (loginResponse.code == 1 && loginResponse.data != null) {
                            Result.success(loginResponse.data.token)
                        } else {
                            Result.failure(Exception(loginResponse.msg))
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

    suspend fun phoneRegister(
        mobile: String,
        smsCode: String,
        deviceId: String,
        nickname: String,
        inviteCode: String
    ): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                val request = RegisterRequest(
                    mobile = mobile,
                    captcha = smsCode,
                    deviceId = deviceId,
                    platform = "android",
                    nickname = nickname,
                    inviteCode = inviteCode
                )
                val jsonBody = json.encodeToString(RegisterRequest.serializer(), request)
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/user/verification-register")
                    .post(jsonBody.toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val loginResponse = json.decodeFromString(
                            LoginResponse.serializer(),
                            response.body.string()
                        )
                        if (loginResponse.code == 1 && loginResponse.data != null) {
                            Result.success(loginResponse.data.token)
                        } else {
                            Result.failure(Exception(loginResponse.msg.ifBlank { "注册失败" }))
                        }
                    } else {
                        Result.failure(httpError(response, "注册失败"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun logout(token: String, deviceId: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = json.encodeToString(
                    LogoutRequest.serializer(),
                    LogoutRequest(deviceId)
                )
                val request = Request.Builder()
                    .url("$baseUrl/v1/user/logout")
                    .post(jsonBody.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use Result.failure(httpError(response, "退出登录失败"))
                    }

                    val logoutResponse = json.decodeFromString(
                        BaseResponse.serializer(),
                        response.body.string()
                    )
                    if (logoutResponse.code == 1) {
                        Result.success(Unit)
                    } else {
                        Result.failure(
                            Exception(logoutResponse.msg.ifBlank { "退出登录失败" })
                        )
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private suspend fun postAccountAction(
        path: String,
        fields: Map<String, String>,
        token: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject { fields.forEach { (key, value) -> put(key, value) } }
            val builder = Request.Builder()
                .url("$baseUrl$path")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
            token?.let { builder.header("token", it) }
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(httpError(response, "操作失败"))
                }
                val result = json.decodeFromString(BaseResponse.serializer(), response.body.string())
                if (result.code == 1) Result.success(Unit)
                else Result.failure(Exception(result.msg.ifBlank { "操作失败" }))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendEmailCode(
        email: String,
        captchaCode: String,
        captchaId: String,
        forPassword: Boolean = false
    ): Result<Unit> = postAccountAction(
        "/v1/verification/get-email-verification-code",
        mapOf(
            "email" to email,
            "typ" to if (forPassword) "forget_password" else "",
            "code" to captchaCode,
            "id" to captchaId
        )
    )

    suspend fun changePassword(email: String, captcha: String, password: String): Result<Unit> =
        postAccountAction(
            "/v1/user/forget-password",
            mapOf("email" to email, "captcha" to captcha, "password" to password)
        )

    suspend fun changeEmail(token: String, email: String, captcha: String): Result<Unit> =
        postAccountAction(
            "/v1/user/change-email-check",
            mapOf("email" to email, "captcha" to captcha),
            token
        )

    suspend fun changePhone(token: String, phone: String, captcha: String): Result<Unit> =
        postAccountAction(
            "/v1/user/change-phone-check",
            mapOf("phone" to phone, "captcha" to captcha),
            token
        )

    suspend fun bindEmail(token: String, email: String, captcha: String): Result<Unit> =
        postAccountAction(
            "/v1/user/bing-email",
            mapOf("email" to email, "captcha" to captcha),
            token
        )

    suspend fun changeInvitationCode(token: String, code: String): Result<Unit> =
        postAccountAction(
            "/v1/user/invite/change-user-invite-code",
            mapOf("code" to code),
            token
        )

    suspend fun getOnlineDevices(token: String): Result<List<DeviceInfo>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl/v1/user/clients")
                .get()
                .header("token", token)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use Result.failure(httpError(response, "获取在线设备失败"))
                }
                val result = OnlineDevicesResponse.ADAPTER.decode(response.body.bytes())
                if (result.status?.code == 1) {
                    Result.success(result.devices)
                } else {
                    Result.failure(Exception(result.status?.msg?.ifBlank { "获取在线设备失败" } ?: "获取在线设备失败"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserInfo(token: String): Result<UserInfo> {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/v1/user/info")
                    .get()
                    .header("token", token)
                    .build()
                
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.bytes()
                        val userInfo = info.ADAPTER.decode(responseBody)
                        
                        if (userInfo.status?.code == 1 && userInfo.data_ != null) {
                            val data = userInfo.data_
                            val mapped = UserInfo(
                                    id = data.id,
                                    name = data.name,
                                    avatarUrl = data.avatar_url,
                                    phone = data.phone,
                                    email = data.email,
                                    coin = data.coin,
                                    isVip = data.is_vip == 1,
                                    invitationCode = data.invitation_code
                                )
                            LocalCache.currentAccountId()?.let { accountId ->
                                LocalCache.recordCoinBalanceDeltaIfChanged(accountId, mapped.coin)
                                LocalCache.putPayload(
                                    accountId = accountId,
                                    kind = LocalCache.KIND_PROFILE,
                                    scope = "info",
                                    payload = json.encodeToString(UserInfo.serializer(), mapped),
                                    ttlMs = 15 * 60_000L
                                )
                            }
                            Result.success(mapped)
                        } else {
                            Result.failure(Exception(userInfo.status?.msg ?: "获取用户信息失败"))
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

    /** 修改昵称 (ProtoBuf) */
    suspend fun editNickname(token: String, nickname: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val protoRequest = edit_nickname_send(name = nickname)
                val requestBody = protoRequest.encode().toRequestBody("application/octet-stream".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/user/edit-nickname")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val protoResponse = edit_nickname.ADAPTER.decode(response.body.bytes())
                        if (protoResponse.status?.code == 1) {
                            Result.success(Unit)
                        } else {
                            Result.failure(Exception(protoResponse.status?.msg ?: "修改昵称失败"))
                        }
                    } else {
                        Result.failure(httpError(response, "修改昵称失败"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /** 修改头像 (ProtoBuf) */
    suspend fun editAvatar(token: String, avatarUrl: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val protoRequest = edit_avatar_send(url = avatarUrl)
                val requestBody = protoRequest.encode().toRequestBody("application/octet-stream".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/user/edit-avatar")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val protoResponse = edit_avatar.ADAPTER.decode(response.body.bytes())
                        if (protoResponse.status?.code == 1) {
                            Result.success(Unit)
                        } else {
                            Result.failure(Exception(protoResponse.status?.msg ?: "修改头像失败"))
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

    /** 修改个人资料 (JSON) */
    suspend fun saveUserData(token: String, profile: SaveUserDataRequest): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = json.encodeToString(SaveUserDataRequest.serializer(), profile)
                val requestBody = jsonBody.toRequestBody("application/json".toMediaType())

                val request = Request.Builder()
                    .url("$baseUrl/v1/user/save-user-data")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val baseResponse = json.decodeFromString(BaseResponse.serializer(), response.body.string())
                        if (baseResponse.code == 1) {
                            Result.success(Unit)
                        } else {
                            Result.failure(Exception(baseResponse.msg.ifBlank { "修改个人资料失败" }))
                        }
                    } else {
                        Result.failure(httpError(response, "修改个人资料失败"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /** 获取个人资料 (JSON) */
    suspend fun getUserData(token: String): Result<UserProfileData> {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/v1/user/get-user-data")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val dataResponse = json.decodeFromString(UserDataResponse.serializer(), response.body.string())
                        if (dataResponse.code == 1 && dataResponse.data != null) {
                            val profile = dataResponse.data.data
                            LocalCache.currentAccountId()?.let { accountId ->
                                LocalCache.putPayload(
                                    accountId = accountId,
                                    kind = LocalCache.KIND_PROFILE,
                                    scope = "data",
                                    payload = json.encodeToString(UserProfileData.serializer(), profile),
                                    ttlMs = 15 * 60_000L
                                )
                            }
                            Result.success(profile)
                        } else {
                            Result.failure(Exception(dataResponse.msg.ifBlank { "获取个人资料失败" }))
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

    /** 获取金币收支记录 */
    suspend fun getCoinRecords(
        token: String,
        page: Int = 1,
        size: Int = 30
    ): Result<List<CoinRecordItem>> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("page", page)
            put("size", size)
        }.toString()
        val paths = listOf("/v1/user/coin-record", "/v1/user/coin-log", "/v1/coin/record")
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
                        throw httpError(resp, "获取金币记录失败")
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
                    lastError = Exception(msg.ifBlank { "获取金币记录失败" })
                    continue
                }
                val records = extractArray(root["data"]).mapIndexedNotNull { idx, el ->
                    val obj = el as? JsonObject ?: return@mapIndexedNotNull null
                    val id = obj.firstLong("id", "recordId", "record_id") ?: (idx + 1).toLong()
                    val amount = obj.firstDouble("amount", "coin", "num", "change", "delta") ?: 0.0
                    val reason = obj.firstString("reason", "desc", "description", "title", "remark", "type_str")
                        .ifBlank { if (amount >= 0) "金币收入" else "金币支出" }
                    val rawTime = obj.firstString("createTimeText", "create_time_str", "timeStr", "createTime", "create_time", "time")
                    val timeText = formatFlexibleTime(rawTime)
                    val balance = obj.firstDouble("balance", "afterCoin", "after_coin", "remain")
                    CoinRecordItem(
                        id = id,
                        amount = amount,
                        reason = reason,
                        timeText = timeText,
                        balance = balance
                    )
                }
                return@withContext Result.success(records)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }

        // Official Yunhu API uses /v1/community/reward-record for coin reward transactions
        val currentAccountId = LocalCache.currentAccountId().orEmpty()
        val timedRewardRecords = mutableListOf<Pair<Long, CoinRecordItem>>()
        var rewardEndpointSucceeded = false

        for (typ in listOf("post", "comment")) {
            try {
                val rewardPayload = buildJsonObject {
                    put("typ", typ)
                    put("page", page)
                    put("size", size)
                }.toString()
                val req = Request.Builder()
                    .url("$baseUrl/v1/community/reward-record")
                    .post(rewardPayload.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = json.decodeFromString(
                            RewardListResponse.serializer(),
                            resp.body.string()
                        )
                        if (parsed.code == 1) {
                            rewardEndpointSucceeded = true
                            parsed.data?.rewards.orEmpty().forEach { item ->
                                val isOutgoing = currentAccountId.isNotBlank() &&
                                    item.senderId == currentAccountId &&
                                    item.recvId != currentAccountId
                                val rawVal = if (isOutgoing) {
                                    item.amount
                                } else if (item.recvAmount > 0.0) {
                                    item.recvAmount
                                } else {
                                    item.amount
                                }
                                val signedAmount = if (isOutgoing) {
                                    -kotlin.math.abs(rawVal)
                                } else {
                                    kotlin.math.abs(rawVal)
                                }
                                val kindLabel = if (typ == "comment" || item.commentId > 0) "评论" else "文章"
                                val targetSummary = item.post?.title?.takeIf { it.isNotBlank() }
                                    ?: item.comment?.content?.trim()?.take(18)?.takeIf { it.isNotBlank() }
                                val senderName = item.sender?.nickname?.takeIf { it.isNotBlank() }
                                val note = item.remark.ifBlank { item.reason }.trim()
                                val reasonText = buildString {
                                    if (isOutgoing) {
                                        append("打赏$kindLabel")
                                    } else {
                                        append("收到${kindLabel}打赏")
                                        if (senderName != null) {
                                            append(" · $senderName")
                                        }
                                    }
                                    if (targetSummary != null) {
                                        append("《$targetSummary》")
                                    } else if (note.isNotEmpty()) {
                                        append("：$note")
                                    }
                                }
                                val epochMillis = when {
                                    item.createTime <= 0L -> 0L
                                    item.createTime < 10_000_000_000L -> item.createTime * 1000L
                                    else -> item.createTime
                                }
                                val timeText = if (item.createTime > 0L) {
                                    formatFlexibleTime(item.createTime.toString())
                                } else {
                                    item.post?.createTimeText.orEmpty()
                                }
                                val uniqueId = if (typ == "comment") {
                                    1_000_000_000L + item.id.toLong()
                                } else {
                                    item.id.toLong()
                                }
                                timedRewardRecords += epochMillis to CoinRecordItem(
                                    id = uniqueId,
                                    amount = signedAmount,
                                    reason = reasonText,
                                    timeText = timeText,
                                    balance = null
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore secondary fallback errors if another source succeeds
            }
        }

        val localRecords = if (page == 1 && currentAccountId.isNotBlank()) {
            LocalCache.getLocalCoinRecords(currentAccountId)
        } else {
            emptyList()
        }

        if (rewardEndpointSucceeded || localRecords.isNotEmpty() || sawUnsupportedEndpoint) {
            val allTimed = buildList {
                addAll(timedRewardRecords)
                localRecords.forEach { localItem ->
                    val duplicateOfReward = timedRewardRecords.any { (rewardMillis, reward) ->
                        rewardMillis > 0L &&
                            kotlin.math.abs(rewardMillis - localItem.id) <= 120_000L &&
                            kotlin.math.abs(reward.amount - localItem.amount) < 0.01
                    }
                    if (!duplicateOfReward) {
                        add(localItem.id to localItem)
                    }
                }
            }
                .sortedByDescending { it.first }
                .map { it.second }
            return@withContext Result.success(allTimed)
        }

        Result.failure(lastError ?: Exception("获取金币记录失败"))
    }

    /** 获取当前用户勋章列表 */
    suspend fun getUserMedals(
        token: String,
        fallbackMedals: List<UserMedal> = emptyList()
    ): Result<List<UserMedalDetail>> = withContext(Dispatchers.IO) {
        val paths = listOf("/v1/medal/list", "/v1/user/medal-list")
        for (path in paths) {
            try {
                val postReq = Request.Builder()
                    .url("$baseUrl$path")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                val bodyText = client.newCall(postReq).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 405) null
                    else if (!resp.isSuccessful) null
                    else resp.body.string()
                } ?: client.newCall(
                    Request.Builder()
                        .url("$baseUrl$path")
                        .get()
                        .header("token", token)
                        .build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body.string()
                } ?: continue

                val root = json.parseToJsonElement(bodyText) as? JsonObject ?: continue
                val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 0
                if (code != 1) continue
                val list = extractArray(root["data"]).mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.firstLong("id", "medalId", "medal_id") ?: return@mapNotNull null
                    val name = obj.firstString("name", "title").ifBlank { "勋章 #$id" }
                    val desc = obj.firstString("desc", "description", "remark")
                    val sort = obj.firstLong("sort", "order") ?: 0L
                    val wearFlag = obj.firstLong("isWear", "is_wear", "wear", "status")
                    val isWearing = wearFlag?.let { it != 0L } ?: (sort > 0L || fallbackMedals.any { it.id == id })
                    UserMedalDetail(
                        id = id,
                        name = name,
                        description = desc,
                        sort = sort,
                        isWearing = isWearing
                    )
                }.sortedWith(compareByDescending<UserMedalDetail> { it.isWearing }.thenBy { it.sort })
                if (list.isNotEmpty() || fallbackMedals.isEmpty()) {
                    return@withContext Result.success(list)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        Result.success(
            fallbackMedals.sortedBy { it.sort }.map { m ->
                UserMedalDetail(
                    id = m.id,
                    name = m.name,
                    sort = m.sort,
                    isWearing = true
                )
            }
        )
    }

    /** 保存勋章佩戴与展示顺序 */
    suspend fun sortUserMedals(
        token: String,
        wearingMedalIds: List<Long>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("ids", buildJsonArray { wearingMedalIds.forEach { add(it) } })
            put("medalIds", buildJsonArray { wearingMedalIds.forEach { add(it) } })
            put(
                "medals",
                buildJsonArray {
                    wearingMedalIds.forEachIndexed { index, id ->
                        add(
                            buildJsonObject {
                                put("id", id)
                                put("sort", index + 1)
                            }
                        )
                    }
                }
            )
        }.toString()
        val paths = listOf("/v1/medal/sort", "/v1/user/medal-sort")
        var lastError: Exception? = null
        for (path in paths) {
            try {
                val req = Request.Builder()
                    .url("$baseUrl$path")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 405) {
                        lastError = Exception("HTTP ${resp.code}")
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        lastError = httpError(resp, "保存勋章顺序失败")
                        return@use
                    }
                    val res = json.decodeFromString(BaseResponse.serializer(), resp.body.string())
                    if (res.code == 1) {
                        return@withContext Result.success(Unit)
                    } else {
                        lastError = Exception(res.msg.ifBlank { "保存勋章顺序失败" })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError ?: Exception("保存勋章顺序失败"))
    }

    private fun extractArray(element: JsonElement?): JsonArray = when (element) {
        is JsonArray -> element
        is JsonObject -> {
            (element["list"] as? JsonArray)
                ?: (element["records"] as? JsonArray)
                ?: (element["medals"] as? JsonArray)
                ?: (element["data"] as? JsonArray)
                ?: JsonArray(emptyList())
        }
        else -> JsonArray(emptyList())
    }

    private fun JsonObject.firstString(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key ->
            (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }.orEmpty()

    private fun JsonObject.firstLong(vararg keys: String): Long? =
        keys.firstNotNullOfOrNull { key ->
            val p = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
            p.longOrNull ?: p.contentOrNull?.toLongOrNull()
        }

    private fun JsonObject.firstDouble(vararg keys: String): Double? =
        keys.firstNotNullOfOrNull { key ->
            val p = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
            p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull()
        }

    private fun formatFlexibleTime(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val numeric = trimmed.toLongOrNull() ?: return trimmed
        val millis = if (numeric < 10_000_000_000L) numeric * 1000L else numeric
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
        }.getOrDefault(trimmed)
    }
}

@Serializable
data class UserInfo(
    val id: String,
    val name: String,
    val avatarUrl: String,
    val phone: String,
    val email: String,
    val coin: Double,
    val isVip: Boolean,
    val invitationCode: String
)
