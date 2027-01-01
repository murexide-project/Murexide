package com.juhao.murexide.repository

import com.juhao.murexide.data.*
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class CommunityRepository(
    private val token: String
) {
    private val client = NetworkClient.okHttpClient
    private val baseUrl get() = NetworkClient.BASE_URL
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun getBaList(typ: Int = 2, size: Int = 50, page: Int = 1): Result<List<BaItem>> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "typ" to typ,
                    "size" to size,
                    "page" to page
                )
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/following-ba-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<BaListResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(result.data?.ba ?: emptyList())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取分区列表失败" }))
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
    
    suspend fun getLatestPosts(size: Int = 20, page: Int = 1): Result<PostListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "typ" to 4,
                    "baId" to 0,
                    "size" to size,
                    "page" to page
                )
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<PostListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data ?: PostListData(emptyList(), 0))
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取最新文章失败" }))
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

    suspend fun getBaListByCreate(userId: String): Result<List<BaItem>> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("userId" to userId)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/list-by-create")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaCreateListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data?.ba ?: emptyList())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取分区失败" }))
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

    suspend fun createBa(name: String, avatar: String = ""): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("name", name)
                    put("avatar", avatar)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/create")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CreateBaResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "创建分区失败" }))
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

    suspend fun editBa(baId: Int, name: String, avatar: String): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("baId", baId)
                    put("name", name)
                    put("avatar", avatar)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/edit")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "编辑分区失败" }))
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

    suspend fun deleteBa(baId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("baId", baId)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/delete")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "删除分区失败" }))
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

    suspend fun manageBa(baId: Int, visibleRange: Int, publishAuthority: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("baId", baId)
                    put("visibleRange", visibleRange)
                    put("publishAuthority", publishAuthority)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/manage")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "保存分区设置失败" }))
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

    suspend fun getBaFollowers(baId: Int, size: Int = 20, page: Int = 1, memberName: String = ""): Result<FollowerListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("id", baId)
                    put("size", size)
                    put("page", page)
                    put("memberName", memberName)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/follower-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<FollowerListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data ?: FollowerListData())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取关注者失败" }))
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

    suspend fun setBaManager(baId: Int, userId: String, userLevel: Int = 2): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("baId", baId)
                    put("userId", userId)
                    put("userLevel", userLevel)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/manage-setting")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "设置失败" }))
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

    /** 查看自己发布的文章 */
    suspend fun getMyPostList(size: Int = 20, page: Int = 1): Result<PostListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("size" to size, "page" to page)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/my-post-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<PostListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data ?: PostListData(emptyList(), 0))
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取我的文章失败" }))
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

    /** 查看自己收藏的文章 (/v1/community/posts/my-collect-list) */
    suspend fun getMyCollectedPosts(size: Int = 20, page: Int = 1): Result<PostListData> {
        return withContext(Dispatchers.IO) {
            val paths = listOf(
                "/v1/community/posts/my-collect-list",
                "/v1/community/posts/collect-list"
            )
            var lastFailure: Result<PostListData> = Result.failure(Exception("获取收藏文章失败"))
            for (path in paths) {
                try {
                    val params = buildJsonObject {
                        put("size", size)
                        put("page", page)
                    }
                    val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                    val httpRequest = Request.Builder()
                        .url("$baseUrl$path")
                        .post(requestBody)
                        .header("token", token)
                        .build()

                    val attempt = client.newCall(httpRequest).execute().use { response ->
                        if (response.isSuccessful) {
                            val result = json.decodeFromString<PostListResponse>(response.body.string())
                            if (result.code == 1) {
                                Result.success(result.data ?: PostListData(emptyList(), 0))
                            } else {
                                Result.failure(Exception(result.msg.ifEmpty { "获取收藏文章失败" }))
                            }
                        } else {
                            Result.failure(Exception("HTTP error: ${response.code}"))
                        }
                    }
                    if (attempt.isSuccess) return@withContext attempt
                    lastFailure = attempt
                } catch (e: Exception) {
                    lastFailure = Result.failure(e)
                }
            }
            lastFailure
        }
    }

    suspend fun getBaInfo(baId: Int): Result<BaDetail> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("id" to baId)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/info")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<BaInfoResponse>(responseBody)

                        if (result.code == 1 && result.data != null) {
                            Result.success(result.data.ba)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取分区信息失败" }))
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

    suspend fun followBa(baId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("baId" to baId, "followSource" to 2)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/user-follow-ba")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) Result.success(true)
                        else Result.failure(Exception(result.msg.ifEmpty { "关注失败" }))
                    } else {
                        Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun unfollowBa(baId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("baId" to baId)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/ba/user-unfollow-ba")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) Result.success(true)
                        else Result.failure(Exception(result.msg.ifEmpty { "取关失败" }))
                    } else {
                        Result.failure(Exception("HTTP error: ${response.code}"))
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun createPost(
        baId: Int,
        title: String,
        content: String,
        contentType: Int,
        groupId: String = "",
        draftId: Int = 0
    ): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("baId", baId)
                    put("groupId", groupId)
                    put("title", title)
                    put("content", content)
                    put("contentType", contentType)
                    put("draftId", draftId)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/create")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CreatePostResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "发布失败" }))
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

    suspend fun editPost(
        postId: Int,
        title: String,
        content: String,
        contentType: Int
    ): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                    put("title", title)
                    put("content", content)
                    put("contentType", contentType)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/edit")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "编辑失败" }))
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

    suspend fun deletePost(
        postId: Int
    ): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/delete")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "删除失败" }))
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

    suspend fun getPostList(baId: Int, size: Int = 20, page: Int = 1): Result<PostListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "typ" to 1,
                    "baId" to baId,
                    "size" to size,
                    "page" to page
                )
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<PostListResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(result.data ?: PostListData(emptyList(), 0))
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取文章列表失败" }))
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

    suspend fun getRecommendPosts(size: Int = 20, page: Int = 1): Result<PostListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "size" to size,
                    "page" to page
                )
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-list-recommend")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<PostListResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(result.data ?: PostListData(emptyList(), 0))
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取推荐文章失败" }))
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

    suspend fun getPostDetail(id: Int): Result<PostDetailData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("id" to id)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-detail")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<PostDetailResponse>(responseBody)

                        if (result.code == 1 && result.data != null) {
                            Result.success(result.data)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取文章详情失败" }))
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

    suspend fun getCommentList(postId: Int, size: Int = 10, page: Int = 1): Result<CommentListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf(
                    "postId" to postId,
                    "size" to size,
                    "page" to page
                )
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/comment/comment-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<CommentListResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(result.data ?: CommentListData())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取评论列表失败" }))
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

    suspend fun getCommentReplyList(commentId: Int, size: Int = 10, page: Int = 1): Result<CommentListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("commentId" to commentId, "size" to size, "page" to page)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url("$baseUrl/v1/community/comment/comment-reply-list")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommentListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data ?: CommentListData())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取回复失败" }))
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

    suspend fun toggleCommentLike(commentId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val requestBody = json.encodeToString(mapOf("id" to commentId))
                    .toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url("$baseUrl/v1/community/comment/comment-like")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "点赞失败" }))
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

    suspend fun toggleLike(postId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("id" to postId)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-like")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<BaseResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "操作失败" }))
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
    
    suspend fun createComment(
        postId: Int,
        content: String,
        commentId: Int = 0
    ): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                    put("commentId", commentId)
                    put("content", content)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
    
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/comment/comment")
                    .post(requestBody)
                    .header("token", token)
                    .build()
    
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "评论失败" }))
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

    /** 删除评论 (/v1/community/comment/delete) */
    suspend fun deleteComment(commentId: Int, postId: Int = 0): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            val paths = listOf(
                "/v1/community/comment/delete",
                "/v1/community/comment/comment-delete"
            )
            var lastError: Exception = Exception("删除评论失败")
            for (path in paths) {
                try {
                    val params = buildJsonObject {
                        put("id", commentId)
                        put("commentId", commentId)
                        if (postId > 0) put("postId", postId)
                    }
                    val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                    val httpRequest = Request.Builder()
                        .url("$baseUrl$path")
                        .post(requestBody)
                        .header("token", token)
                        .build()

                    val ok = client.newCall(httpRequest).execute().use { response ->
                        if (response.isSuccessful) {
                            val result = json.decodeFromString<BaseResponse>(response.body.string())
                            if (result.code == 1) {
                                true
                            } else {
                                lastError = Exception(result.msg.ifEmpty { "删除评论失败" })
                                false
                            }
                        } else {
                            lastError = Exception("HTTP error: ${response.code}")
                            false
                        }
                    }
                    if (ok) return@withContext Result.success(true)
                } catch (e: Exception) {
                    lastError = e
                }
            }
            Result.failure(lastError)
        }
    }

    suspend fun toggleCollect(postId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = mapOf("id" to postId)
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-collect")
                    .post(requestBody)
                    .header("token", token)
                    .build()

                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val responseBody = response.body.string()
                        val result = json.decodeFromString<BaseResponse>(responseBody)

                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "操作失败" }))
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

    suspend fun toggleSticky(postId: Int): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/edit-sticky")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "置顶操作失败" }))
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

    suspend fun rewardPost(postId: Int, recvId: String, amount: Double): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                    put("recvId", recvId)
                    put("amount", amount)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-reward")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "打赏失败" }))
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

    suspend fun rewardComment(postId: Int, commentId: Int, amount: Double): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("postId", postId)
                    put("commentId", commentId)
                    put("amount", amount)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/comment/comment-reward")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<BaseResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "打赏评论失败" }))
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

    suspend fun getRewardRecords(typ: String = "post", size: Int = 20, page: Int = 1): Result<RewardListData> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("typ", typ)
                    put("size", size)
                    put("page", page)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/reward-record")
                    .post(requestBody)
                    .header("token", token)
                    .build()
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<RewardListResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data ?: RewardListData())
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "获取打赏记录失败" }))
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
    
    suspend fun searchPosts(
        keyword: String,
        size: Int = 20,
        page: Int = 1
    ): Result<List<PostItem>> {
        return withContext(Dispatchers.IO) {
            try {
                val params = buildJsonObject {
                    put("typ", 3)
                    put("keyword", keyword)
                    put("size", size)
                    put("page", page)
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
    
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/search")
                    .post(requestBody)
                    .header("token", token)
                    .build()
    
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<SearchResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(result.data?.posts.orEmpty().map { it.toPostItem() })
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "搜索失败" }))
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
    
    suspend fun forwardPost(
        postId: Int,
        targets: List<ForwardTarget>
    ): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                if (targets.isEmpty()) {
                    return@withContext Result.failure(Exception("请选择至少一个会话"))
                }
                val receive = targets.map { target ->
                    buildJsonObject {
                        put("chatId", target.chatId)
                        put("chatType", target.chatType)
                    }
                }
                val params = buildJsonObject {
                    put("postId", postId)
                    put("receive", kotlinx.serialization.json.JsonArray(receive))
                }
                val requestBody = json.encodeToString(params).toRequestBody("application/json".toMediaType())
    
                val httpRequest = Request.Builder()
                    .url("$baseUrl/v1/community/posts/post-forward")
                    .post(requestBody)
                    .header("token", token)
                    .header("User-Agent", "android 1.6.32")
                    .build()
    
                client.newCall(httpRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val result = json.decodeFromString<CommonResponse>(response.body.string())
                        if (result.code == 1) {
                            Result.success(true)
                        } else {
                            Result.failure(Exception(result.msg.ifEmpty { "分享失败" }))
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
