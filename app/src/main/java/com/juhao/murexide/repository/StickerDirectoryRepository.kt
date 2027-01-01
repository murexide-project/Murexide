package com.juhao.murexide.repository

import com.juhao.murexide.data.StickerDirectoryErrorResponse
import com.juhao.murexide.data.StickerDirectoryPack
import com.juhao.murexide.data.StickerDirectoryPackDetailResponse
import com.juhao.murexide.data.StickerDirectoryPackListResponse
import com.juhao.murexide.data.StickerDirectoryPage
import com.juhao.murexide.data.StickerDirectoryPreviewItem
import com.juhao.murexide.data.StickerDirectorySort
import com.juhao.murexide.data.StickerDirectoryStickersResponse
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * 云湖表情包目录查询接口客户端
 * 接口文档: https://yhsticker.us.ci/api/docs
 */
class StickerDirectoryRepository {
    private val client = NetworkClient.okHttpClient
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun searchPacks(
        name: String? = null,
        authorName: String? = null,
        authorId: String? = null,
        packId: Long? = null,
        sort: StickerDirectorySort = StickerDirectorySort.CREATED_DESC,
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0
    ): Result<StickerDirectoryPage> = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = "$BASE_URL/api/v1/packs".toHttpUrl().newBuilder()
            name?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_QUERY_LENGTH)?.let {
                urlBuilder.addQueryParameter("name", it)
            }
            authorName?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_QUERY_LENGTH)?.let {
                urlBuilder.addQueryParameter("author_name", it)
            }
            authorId?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_QUERY_LENGTH)?.let {
                urlBuilder.addQueryParameter("author_id", it)
            }
            packId?.takeIf { it >= 1L }?.let {
                urlBuilder.addQueryParameter("id", it.toString())
            }
            urlBuilder.addQueryParameter("sort", sort.apiValue)
            urlBuilder.addQueryParameter("limit", limit.coerceIn(1, MAX_LIMIT).toString())
            urlBuilder.addQueryParameter("offset", offset.coerceIn(0, MAX_OFFSET).toString())

            val request = Request.Builder()
                .url(urlBuilder.build())
                .get()
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception(parseErrorMessage(raw, response.code)))
                }
                val parsed = json.decodeFromString<StickerDirectoryPackListResponse>(raw)
                Result.success(
                    StickerDirectoryPage(
                        total = parsed.total,
                        items = parsed.data
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPackById(packId: Long): Result<StickerDirectoryPack> = withContext(Dispatchers.IO) {
        try {
            val url = "$BASE_URL/api/v1/packs/$packId".toHttpUrl()
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception(parseErrorMessage(raw, response.code)))
                }
                val parsed = json.decodeFromString<StickerDirectoryPackDetailResponse>(raw)
                val pack = parsed.data
                if (pack != null) {
                    Result.success(pack)
                } else {
                    Result.failure(Exception("未找到该表情包"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getUserPacks(
        userId: String,
        sort: StickerDirectorySort = StickerDirectorySort.CREATED_DESC,
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0
    ): Result<StickerDirectoryPage> = withContext(Dispatchers.IO) {
        try {
            val trimmedUserId = userId.trim()
            if (trimmedUserId.isEmpty()) {
                return@withContext Result.success(StickerDirectoryPage(0, emptyList()))
            }
            val url = "$BASE_URL/api/v1/users".toHttpUrl().newBuilder()
                .addPathSegment(trimmedUserId)
                .addPathSegment("packs")
                .addQueryParameter("sort", sort.apiValue)
                .addQueryParameter("limit", limit.coerceIn(1, MAX_LIMIT).toString())
                .addQueryParameter("offset", offset.coerceIn(0, MAX_OFFSET).toString())
                .build()

            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) {
                    return@use Result.failure(Exception(parseErrorMessage(raw, response.code)))
                }
                val parsed = json.decodeFromString<StickerDirectoryPackListResponse>(raw)
                Result.success(
                    StickerDirectoryPage(
                        total = parsed.total,
                        items = parsed.data
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getCachedPackStickers(packId: Long): List<StickerDirectoryPreviewItem>? =
        previewCache[packId]

    suspend fun getPackStickers(
        packId: Long,
        forceRefresh: Boolean = false
    ): Result<List<StickerDirectoryPreviewItem>> {
        if (!forceRefresh) {
            previewCache[packId]?.let { return Result.success(it) }
        }
        return previewSemaphore.withPermit {
            if (!forceRefresh) {
                previewCache[packId]?.let { return@withPermit Result.success(it) }
            }
            withContext(Dispatchers.IO) {
                try {
                    val url = "$BASE_URL/api/v1/packs/$packId/stickers".toHttpUrl()
                    val request = Request.Builder()
                        .url(url)
                        .get()
                        .header("Accept", "application/json")
                        .build()

                    client.newCall(request).execute().use { response ->
                        val raw = response.body.string()
                        if (!response.isSuccessful) {
                            return@use Result.failure(
                                Exception(parseErrorMessage(raw, response.code))
                            )
                        }
                        val parsed = json.decodeFromString<StickerDirectoryStickersResponse>(raw)
                        previewCache[packId] = parsed.data
                        Result.success(parsed.data)
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }
    }

    private fun parseErrorMessage(rawBody: String, statusCode: Int): String {
        val apiMessage = runCatching {
            json.decodeFromString<StickerDirectoryErrorResponse>(rawBody).error?.message
        }.getOrNull()?.takeIf { it.isNotBlank() }

        return apiMessage ?: when (statusCode) {
            400 -> "查询参数无效"
            404 -> "未找到对应的表情包"
            409 -> "表情包索引已更新，请刷新重试"
            414 -> "查询条件过长"
            503 -> "表情包查询服务暂不可用，请稍后再试"
            else -> "请求失败 (HTTP $statusCode)"
        }
    }

    companion object {
        const val BASE_URL = "https://yhsticker.us.ci"
        const val DEFAULT_PAGE_SIZE = 30
        private const val MAX_LIMIT = 500
        private const val MAX_OFFSET = 20_000
        private const val MAX_QUERY_LENGTH = 128

        private val previewCache = ConcurrentHashMap<Long, List<StickerDirectoryPreviewItem>>()
        private val previewSemaphore = Semaphore(permits = 4)
    }
}
