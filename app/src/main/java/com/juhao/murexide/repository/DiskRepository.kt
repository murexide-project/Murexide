package com.juhao.murexide.repository

import com.juhao.murexide.data.DiskFileItem
import com.juhao.murexide.data.DiskListResponse
import com.juhao.murexide.data.DiskSizeResponse
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class DiskRepository {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun postJsonObject(
        path: String,
        token: String,
        payload: JsonObject
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$baseUrl$path")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("token", token)
                .build()
            client.newCall(request).execute().use { resp ->
                val bodyStr = resp.body.string()
                if (resp.isSuccessful) {
                    Result.success(bodyStr)
                } else {
                    val serverMsg = runCatching {
                        JSONObject(bodyStr).optString("msg")
                    }.getOrNull().orEmpty()
                    Result.failure(
                        HttpStatusException(
                            code = resp.code,
                            message = serverMsg.ifBlank { "HTTP ${resp.code}" }
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private class HttpStatusException(
        val code: Int,
        override val message: String
    ) : Exception(message)

    private fun parseOperationStatus(body: String, defaultError: String) {
        val obj = JSONObject(body)
        val code = obj.optInt("code", 0)
        if (code != 1) {
            val msg = obj.optString("msg", "").trim()
            throw Exception(msg.ifEmpty { defaultError })
        }
    }

    private fun mapToJsonObject(body: Map<String, Any?>): JsonObject = buildJsonObject {
        body.forEach { (k, v) ->
            when (v) {
                is String -> put(k, v)
                is Int -> put(k, v)
                is Long -> put(k, v)
                is Boolean -> put(k, v)
                is JsonElement -> put(k, v)
                null -> put(k, "")
            }
        }
    }

    suspend fun listFiles(
        token: String,
        chatId: String,
        folderId: Long,
        sort: String = "name_asc"
    ): Result<List<DiskFileItem>> = withContext(Dispatchers.IO) {
        postJsonObject(
            path = "/v1/disk/file-list",
            token = token,
            payload = mapToJsonObject(
                mapOf(
                    "chatId" to chatId,
                    "chatType" to 2,
                    "folderId" to folderId,
                    "sort" to sort
                )
            )
        ).mapCatching { body ->
            val parsed = json.decodeFromString(DiskListResponse.serializer(), body)
            if (parsed.code == 1) parsed.data?.list.orEmpty()
            else throw Exception(parsed.msg.ifEmpty { "获取列表失败" })
        }
    }

    suspend fun getTotalSize(token: String, chatId: String): Result<Long> =
        withContext(Dispatchers.IO) {
            postJsonObject(
                path = "/v1/disk/file-size",
                token = token,
                payload = mapToJsonObject(mapOf("chatId" to chatId, "chatType" to 2))
            ).mapCatching { body ->
                val parsed = json.decodeFromString(DiskSizeResponse.serializer(), body)
                if (parsed.code == 1) parsed.data?.totalSize ?: 0L
                else throw Exception(parsed.msg.ifEmpty { "获取大小失败" })
            }
        }

    suspend fun createFolder(
        token: String,
        chatId: String,
        folderName: String,
        parentFolderId: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        postJsonObject(
            path = "/v1/disk/create-folder",
            token = token,
            payload = mapToJsonObject(
                mapOf(
                    "chatId" to chatId,
                    "chatType" to 2,
                    "folderName" to folderName,
                    "parentFolderId" to parentFolderId
                )
            )
        ).mapCatching { body ->
            parseOperationStatus(body, "创建文件夹失败")
        }
    }

    suspend fun uploadFile(
        token: String,
        chatId: String,
        fileSizeBytes: Long,
        fileName: String,
        fileMd5WithExt: String,
        fileEtag: String,
        qiniuKey: String,
        folderId: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        postJsonObject(
            path = "/v1/disk/upload-file",
            token = token,
            payload = mapToJsonObject(
                mapOf(
                    "chatId" to chatId,
                    "chatType" to 2,
                    "fileSize" to fileSizeBytes,
                    "fileName" to fileName,
                    "fileMd5" to fileMd5WithExt,
                    "fileEtag" to fileEtag,
                    "qiniuKey" to qiniuKey,
                    "folderId" to folderId
                )
            )
        ).mapCatching { body ->
            parseOperationStatus(body, "写入群云盘失败")
        }
    }

    suspend fun rename(
        token: String,
        chatId: String,
        id: Long,
        objectType: Int,
        name: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("chatId", chatId)
            put("groupId", chatId)
            put("chatType", 2)
            put("id", id)
            put("objectType", objectType)
            put("name", name)
            if (objectType == 1) {
                put("folderId", id)
                put("folderName", name)
            } else {
                put("fileId", id)
                put("fileName", name)
            }
        }
        postJsonObject("/v1/disk/rename", token, payload).mapCatching { body ->
            parseOperationStatus(body, "重命名失败")
        }
    }

    suspend fun remove(
        token: String,
        chatId: String,
        id: Long,
        objectType: Int,
        parentFolderId: Long = 0L
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val idsArray: JsonArray = buildJsonArray { add(JsonPrimitive(id)) }
        val payload = buildJsonObject {
            put("chatId", chatId)
            put("groupId", chatId)
            put("chatType", 2)
            put("id", id)
            put("ids", idsArray)
            put("objectType", objectType)
            put("parentFolderId", parentFolderId)
            if (objectType == 1) {
                put("folderId", id)
            } else {
                put("fileId", id)
                put("folderId", parentFolderId)
            }
        }

        val candidatePaths = buildList {
            add("/v1/disk/remove")
            add("/v1/disk/delete")
            if (objectType == 1) {
                add("/v1/disk/delete-folder")
                add("/v1/disk/remove-folder")
            } else {
                add("/v1/disk/delete-file")
                add("/v1/disk/remove-file")
            }
        }

        var primaryResult: Result<Unit>? = null
        for (path in candidatePaths) {
            val attempt = postJsonObject(path, token, payload).mapCatching { body ->
                parseOperationStatus(body, "删除失败")
            }
            if (attempt.isSuccess) {
                return@withContext Result.success(Unit)
            }
            if (primaryResult == null) {
                primaryResult = attempt
            }
            val err = attempt.exceptionOrNull()
            // Stop retrying alternate routes if server responded with an explicit business permission error
            val msg = err?.message.orEmpty()
            val isRouteError = (err is HttpStatusException && (err.code == 404 || err.code == 405)) ||
                msg.contains("404") ||
                msg.contains("not found", ignoreCase = true)
            if (!isRouteError && msg.isNotBlank() &&
                (msg.contains("权限") || msg.contains("群主") || msg.contains("管理员") || msg.contains("非空"))
            ) {
                return@withContext attempt
            }
        }
        primaryResult ?: Result.failure(Exception("删除失败"))
    }
}