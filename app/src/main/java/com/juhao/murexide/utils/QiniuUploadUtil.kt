package com.juhao.murexide.utils

import android.net.Uri
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.juhao.murexide.data.MessageMedia
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.Serializable

@Serializable
data class QiniuUploadResponse(
    val key: String,
    val hash: String = "",
    val fsize: Long = 0L,
    val fileType: String = "application/octet-stream",
    val width: Long? = null,
    val height: Long? = null,
    val fileSuffix: String = ""
) {
    fun toMessageMedia(): MessageMedia = MessageMedia(
        fileKey = key,
        fileHash = hash,
        fileType = fileType,
        width = width,
        height = height,
        fileSize = fsize,
        fileSuffix = fileSuffix
    )
}

internal fun orientedMediaDimensions(
    width: Long?,
    height: Long?,
    rotationDegrees: Int = 0
): Pair<Long, Long>? {
    if (width == null || height == null || width <= 0L || height <= 0L) return null
    val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
    return if (normalizedRotation == 90 || normalizedRotation == 270) {
        height to width
    } else {
        width to height
    }
}

private class UploadProgressRequestBody(
    private val delegate: RequestBody,
    private val onProgress: (Float) -> Unit
) : RequestBody() {
    override fun contentType(): MediaType? = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun writeTo(sink: BufferedSink) {
        val totalBytes = contentLength()
        var writtenBytes = 0L
        val countingSink = object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                super.write(source, byteCount)
                writtenBytes += byteCount
                if (totalBytes > 0L) {
                    onProgress((writtenBytes.toFloat() / totalBytes).coerceIn(0f, 0.99f))
                }
            }
        }
        val bufferedSink = countingSink.buffer()
        delegate.writeTo(bufferedSink)
        bufferedSink.flush()
    }
}

class QiniuUploader(
    context: Context,
    private val userToken: String,
    private val uploadType: Int = 1,
    private val keyPrefix: String = ""
) {
    companion object {
        // 图片配置
        private const val IMAGE_DEFAULT_UPLOAD_HOST = "upload-z2.qiniup.com"
        private const val IMAGE_BUCKET = "chat-68"
        
        // 视频配置
        private const val VIDEO_DEFAULT_UPLOAD_HOST = "upload-cn-east-2.qiniup.com"
        private const val VIDEO_BUCKET = "chat68-video"
        
        // 文件配置
        private const val FILE_DEFAULT_UPLOAD_HOST = "upload-z2.qiniup.com"
        private const val FILE_BUCKET = "chat68-file"
        
        // 音频配置
        private const val AUDIO_DEFAULT_UPLOAD_HOST = "upload-z2.qiniup.com"
        private const val AUDIO_BUCKET = "chat68-audio"
        
        private val ALLOWED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
        private val ALLOWED_VIDEO_EXTENSIONS = setOf("mp4", "avi", "mov", "mkv", "flv", "wmv", "3gp")
        
        private const val CONNECTION_TIMEOUT_SECONDS = 60L
        private const val READ_TIMEOUT_SECONDS = 60L
        private const val WRITE_TIMEOUT_SECONDS = 60L
    }
    
    private val json = Json {
        ignoreUnknownKeys = true
    }
    
    private val tokenUrl = when (uploadType) {
        1 -> "https://chat-go.jwzhd.com/v1/misc/qiniu-token"
        2 -> "https://chat-go.jwzhd.com/v1/misc/qiniu-token-video"
        3 -> "https://chat-go.jwzhd.com/v1/misc/qiniu-token2"
        else -> "https://chat-go.jwzhd.com/v1/misc/qiniu-token-audio"
    }
    
    private val defaultUploadHost: String
        get() = when (uploadType) {
            1 -> IMAGE_DEFAULT_UPLOAD_HOST
            2 -> VIDEO_DEFAULT_UPLOAD_HOST
            3 -> FILE_DEFAULT_UPLOAD_HOST
            else -> AUDIO_DEFAULT_UPLOAD_HOST
        }
    
    private val bucket: String
        get() = when (uploadType) {
            1 -> IMAGE_BUCKET
            2 -> VIDEO_BUCKET
            3 -> FILE_BUCKET
            else -> AUDIO_BUCKET
        }
    
    private val allowedExtensions: Set<String>?
        get() = when (uploadType) {
            1 -> ALLOWED_IMAGE_EXTENSIONS
            2 -> ALLOWED_VIDEO_EXTENSIONS
            else -> null
        }
    
    private val appContext = context.applicationContext

    private val client = OkHttpClient.Builder()
        .connectTimeout(CONNECTION_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private fun isUrl(input: String): Boolean {
        return input.startsWith("http://") || input.startsWith("https://")
    }

    private fun md5Hex(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun getUploadToken(): String {
        if (userToken.isEmpty()) {
            throw IllegalStateException("user_token is empty")
        }
    
        val request = Request.Builder()
            .url(tokenUrl)
            .header("token", userToken)
            .get()
            .build()
    
        return withContext(Dispatchers.IO) {
            val response = client.newCall(request).execute()
            response.use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Failed to get upload token: ${response.code}")
                }
    
                val body = response.body.string()
    
                try {
                    val json = json.parseToJsonElement(body).jsonObject
                    val token = json["data"]
                        ?.jsonObject
                        ?.get("token")
                        ?.jsonPrimitive
                        ?.content
                        ?: throw IOException("Token not found in response")
                    
                    token
                } catch (e: Exception) {
                    throw IOException("Failed to parse response: ${e.message}")
                }
            }
        }
    }

    private suspend fun queryUploadHost(uploadToken: String): String {
        val ak = uploadToken.substringBefore(":")
        val url = "https://api.qiniu.com/v4/query?ak=$ak&bucket=$bucket"
    
        return withContext(Dispatchers.IO) {
            try {
                val response = client.newCall(Request.Builder().url(url).get().build()).execute()
                response.use { response ->
                    if (!response.isSuccessful) return@withContext defaultUploadHost
    
                    val body = response.body.string()
    
                    try {
                        val json = json.parseToJsonElement(body).jsonObject
                        val hosts = json["hosts"]?.jsonArray ?: return@withContext defaultUploadHost
                        
                        if (hosts.isNotEmpty()) {
                            val firstHost = hosts[0].jsonObject
                            val up = firstHost["up"]?.jsonObject ?: return@withContext defaultUploadHost
                            val domains = up["domains"]?.jsonArray ?: return@withContext defaultUploadHost
                            
                            if (domains.isNotEmpty()) {
                                val domain = domains[0].jsonPrimitive.content
                                return@withContext domain
                            }
                        }
                    } catch (_: Exception) {}
    
                    defaultUploadHost
                }
            } catch (_: Exception) {
                defaultUploadHost
            }
        }
    }

    private suspend fun prepareFile(file: File): Pair<File, String> {
        val ext = file.extension.ifEmpty {
            when (uploadType) {
                1 -> "bin"
                2 -> "mp4"
                else -> "bin"
            }
        }
        return file to ext
    }

    private fun parseUploadResponse(responseBody: String): QiniuUploadResponse {
        return try {
            json.decodeFromString<QiniuUploadResponse>(responseBody)
        } catch (e: Exception) {
            throw IOException("Failed to parse response: ${e.message}")
        }
    }

    private fun enrichUploadResponse(
        response: QiniuUploadResponse,
        uploadFile: File,
        suffix: String
    ): QiniuUploadResponse {
        val fallbackMimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(suffix.lowercase())
            ?: when (uploadType) {
                1 -> "image/$suffix"
                2 -> "video/$suffix"
                else -> "application/octet-stream"
            }

        val (mimeType, dimensions) = when (uploadType) {
            1 -> readImageMetadata(uploadFile, fallbackMimeType)
            2 -> readVideoMetadata(uploadFile, fallbackMimeType)
            else -> fallbackMimeType to null
        }

        return response.copy(
            fsize = response.fsize.takeIf { it > 0L } ?: uploadFile.length(),
            fileType = mimeType,
            width = dimensions?.first,
            height = dimensions?.second,
            fileSuffix = suffix
        )
    }

    private fun readImageMetadata(
        file: File,
        fallbackMimeType: String
    ): Pair<String, Pair<Long, Long>?> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        val dimensions = orientedMediaDimensions(
            width = options.outWidth.toLong(),
            height = options.outHeight.toLong()
        )
        return (options.outMimeType ?: fallbackMimeType) to dimensions
    }

    private fun readVideoMetadata(
        file: File,
        fallbackMimeType: String
    ): Pair<String, Pair<Long, Long>?> {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val width = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                )?.toLongOrNull()
                val height = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                )?.toLongOrNull()
                val rotation = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
                )?.toIntOrNull() ?: 0
                val mimeType = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_MIMETYPE
                ) ?: fallbackMimeType
                mimeType to orientedMediaDimensions(width, height, rotation)
            } finally {
                retriever.release()
            }
        }.getOrElse {
            fallbackMimeType to null
        }
    }

    suspend fun upload(
        input: String,
        resourceKey: String? = null,
        onProgress: (Float) -> Unit = {}
    ): Result<QiniuUploadResponse> {
        return withContext(Dispatchers.IO) {
            val filesToClean = mutableListOf<File>()
            
            try {
                coroutineContext.ensureActive()
                
                val inputPath = input.trim()
                if (inputPath.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("Input is empty"))
                }
                onProgress(0f)
    
                val cacheDir = appContext.cacheDir
                val timestamp = System.currentTimeMillis()
                val uniqueId = UUID.randomUUID().toString().take(8)
                
                val isRemoteUrl = isUrl(inputPath)
                val srcFile = if (isRemoteUrl) {
                    val downloadFile = File(cacheDir, "imgutil_${timestamp}_${uniqueId}.bin")
                    
                    val request = Request.Builder().url(inputPath).build()
                    val response = client.newCall(request).execute()
                    response.use { response ->
                        if (!response.isSuccessful) {
                            return@withContext Result.failure(IOException("Download failed: ${response.code}"))
                        }

                        response.body.byteStream().use { inputStream ->
                            val buffer = ByteArray(8192)
                            downloadFile.outputStream().use { outputStream ->
                                var bytesRead: Int
                                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                    coroutineContext.ensureActive()
                                    outputStream.write(buffer, 0, bytesRead)
                                }
                            }
                        }
                    }
                    
                    filesToClean.add(downloadFile)
                    downloadFile
                } else {
                    val file = File(inputPath)
                    if (!file.exists()) {
                        return@withContext Result.failure(IOException("File not found: $inputPath"))
                    }
                    file
                }
    
                coroutineContext.ensureActive()
    
                val (uploadFile, ext) = prepareFile(srcFile)
                if (uploadFile != srcFile) {
                    filesToClean.add(uploadFile)
                }
    
    
                val safeExt = ext.replace(Regex("[^a-zA-Z0-9]"), "").ifEmpty { "bin" }
                if (uploadType != 3) {
                    allowedExtensions?.let {
                        if (!it.contains(safeExt.lowercase())) {
                            if (uploadType == 1) {
                                return@withContext Result.failure(
                                    IllegalArgumentException("Unsupported image format: $safeExt")
                                )
                            }
                        }
                    }
                }
    
                val md5 = md5Hex(uploadFile)
                require(resourceKey == null || Regex("[a-zA-Z0-9_.-]{1,240}").matches(resourceKey))
                val key = resourceKey ?: if (keyPrefix.isNotEmpty()) "$keyPrefix$md5" else "$md5.$safeExt"
    
                val uploadToken = try {
                    getUploadToken()
                } catch (e: Exception) {
                    return@withContext Result.failure(IOException("Failed to get upload token: ${e.message}"))
                }
    
    
                val host = queryUploadHost(uploadToken)
                val uploadUrl = "https://$host"
    
                val mediaType = "application/octet-stream".toMediaTypeOrNull()
                    ?: throw IllegalStateException("Invalid media type")
    
                val requestBody = UploadProgressRequestBody(
                    delegate = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("token", uploadToken)
                        .addFormDataPart("key", key)
                        .addFormDataPart(
                            "file",
                            uploadFile.name,
                            uploadFile.asRequestBody(mediaType)
                        )
                        .build(),
                    onProgress = onProgress
                )
    
    
                coroutineContext.ensureActive()
    
                val request = Request.Builder()
                    .url(uploadUrl)
                    .post(requestBody)
                    .build()
    
                val response = client.newCall(request).execute()
                response.use { response ->
                    val responseBody = response.body.string()

                    if (!response.isSuccessful && responseBody.contains("no such domain")) {
                        onProgress(0f)
                        val fallbackUrl = "https://$defaultUploadHost"
                        val fallbackRequest = Request.Builder()
                            .url(fallbackUrl)
                            .post(requestBody)
                            .build()

                        val fallbackResponse = client.newCall(fallbackRequest).execute()
                        fallbackResponse.use { fallbackResponse ->
                            val fallbackBody = fallbackResponse.body.string()
                            if (!fallbackResponse.isSuccessful) {
                                return@withContext Result.failure(IOException("Upload failed: ${fallbackResponse.code} - $fallbackBody"))
                            }
                            val uploadResponse = enrichUploadResponse(
                                response = parseUploadResponse(fallbackBody),
                                uploadFile = uploadFile,
                                suffix = safeExt
                            )
                            onProgress(1f)
                            return@withContext Result.success(uploadResponse)
                        }
                    }

                    if (!response.isSuccessful) {
                        return@withContext Result.failure(IOException("Upload failed: ${response.code} - $responseBody"))
                    }

                    val uploadResponse = enrichUploadResponse(
                        response = parseUploadResponse(responseBody),
                        uploadFile = uploadFile,
                        suffix = safeExt
                    )
                    onProgress(1f)
                    Result.success(uploadResponse)
                }
    
            } catch (e: CancellationException) {
                Result.failure(e)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                filesToClean.forEach { file ->
                    try {
                        if (file.exists()) {
                            file.delete()
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }
    
    suspend fun uploadFromUri(
        context: Context,
        uri: Uri,
        onProgress: (Float) -> Unit = {}
    ): Result<QiniuUploadResponse> {
        return withContext(Dispatchers.IO) {
            val workDir = File(context.cacheDir, "file_upload_${UUID.randomUUID()}")
            check(workDir.mkdir()) { "无法创建上传缓存" }
            try {
                val fileName = sanitizeDownloadFileName(getFileName(context, uri))
                val cacheFile = File(workDir, fileName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    cacheFile.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                } ?: return@withContext Result.failure(IOException("无法读取文件"))
                upload(cacheFile.absolutePath, onProgress = onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                check(workDir.canonicalFile.parentFile == context.cacheDir.canonicalFile)
                workDir.deleteRecursively()
            }
        }
    }
    
    private fun getFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    return cursor.getString(nameIndex)
                }
            }
        }
        return uri.lastPathSegment ?: "file_${System.currentTimeMillis()}"
    }
}
