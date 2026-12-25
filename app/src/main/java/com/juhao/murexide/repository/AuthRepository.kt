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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody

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
