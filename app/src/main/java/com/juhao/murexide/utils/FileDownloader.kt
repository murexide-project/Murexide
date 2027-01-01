package com.juhao.murexide.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val FILE_DOWNLOAD_REFERER = "http://myapp.jwznb.com"

internal fun sanitizeDownloadFileName(fileName: String): String =
    sanitizeAndCapDownloadFileName(fileName)

internal fun downloadDisplayName(fileName: String, collisionIndex: Int): String {
    require(collisionIndex >= 0)
    return buildNumberedDownloadName(fileName, collisionIndex)
}

object FileDownloader {

    private val client = NetworkClient.okHttpClient.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun downloadFileWithProgress(
        url: String,
        fileName: String,
        context: Context,
        onProgress: (Float) -> Unit,
        onComplete: (String) -> Unit,
        onError: (String) -> Unit,
        onCallCreated: ((okhttp3.Call) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        var call: okhttp3.Call? = null
        try {
            val safeFileName = sanitizeDownloadFileName(fileName)
            val request = Request.Builder()
                .url(url)
                .addHeader("Referer", FILE_DOWNLOAD_REFERER)
                .build()

            val activeCall = client.newCall(request)
            call = activeCall
            onCallCreated?.invoke(activeCall)
            val isCancelled = { activeCall.isCanceled() }

            val savedPath = activeCall.execute().use { response ->
                if (!response.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        onError("HTTP ${response.code}")
                    }
                    return@withContext
                }

                val contentLength = response.body.contentLength()
                response.body.byteStream().use { inputStream ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        saveToDownloadWithMediaStore(
                            context,
                            safeFileName,
                            inputStream,
                            contentLength,
                            onProgress,
                            isCancelled
                        )
                    } else {
                        saveToDownloadLegacy(
                            context,
                            safeFileName,
                            inputStream,
                            contentLength,
                            onProgress,
                            isCancelled
                        )
                    }
                }
            }

            withContext(Dispatchers.Main) {
                onComplete(savedPath)
                openFile(context, savedPath, safeFileName)
            }
        } catch (e: IOException) {
            if (call?.isCanceled() == true) return@withContext
            withContext(Dispatchers.Main) {
                onError(e.message ?: "网络错误")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (call?.isCanceled() == true) return@withContext
            withContext(Dispatchers.Main) {
                onError(e.message ?: "下载失败")
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToDownloadWithMediaStore(
        context: Context,
        fileName: String,
        inputStream: java.io.InputStream,
        contentLength: Long,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        val resolver = context.contentResolver
        val uri = insertPendingMurexideDownload(
            context = context,
            rawDisplayName = fileName,
            explicitMimeType = resolveMimeTypeFromFileName(fileName)
        )

        try {
            resolver.openOutputStream(uri)?.use { outputStream ->
                copyWithProgress(inputStream, outputStream, contentLength, onProgress, isCancelled)
            } ?: throw IOException("无法写入文件")

            fixSuffixAfterExtension(context, resolver, uri, fileName)
            val publishedValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            if (resolver.update(uri, publishedValues, null, null) <= 0) {
                throw IOException("无法发布下载文件")
            }
            return uri.toString()
        } catch (error: Throwable) {
            runCatching { resolver.delete(uri, null, null) }.let { }
            throw error
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun fixSuffixAfterExtension(
        context: Context,
        resolver: android.content.ContentResolver,
        uri: Uri,
        requestedName: String
    ) {
        val (_, ext) = splitDownloadFileName(requestedName)
        if (ext.isEmpty()) return

        val actual = queryDisplayName(resolver, uri) ?: return
        val pattern = Regex("^(.*)" + Regex.escape(ext) + "\\s*\\((\\d+)\\)$")
        val match = pattern.matchEntire(actual) ?: return
        val stem = match.groupValues[1]
        val index = match.groupValues[2]

        val corrected = getUniqueDisplayName(context, resolver, "$stem($index)$ext")
        if (corrected == actual) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, corrected)
            }
            resolver.update(uri, values, null, null)
        } catch (_: Exception) {
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryDisplayName(
        resolver: android.content.ContentResolver,
        uri: Uri
    ): String? {
        val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
        return runCatching {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun saveToDownloadLegacy(
        context: Context,
        fileName: String,
        inputStream: java.io.InputStream,
        contentLength: Long,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ): String {
        if (requiresLegacyWritePermission(context)) {
            throw LegacyStoragePermissionRequiredException()
        }

        val downloadDir = legacyMurexideDownloadDirectory(context)
        if (!downloadDir.exists() && !downloadDir.mkdirs()) {
            throw IOException("无法创建下载目录")
        }

        val file = createUniqueLegacyDownloadFile(downloadDir, fileName)
        try {
            FileOutputStream(file).use { outputStream ->
                copyWithProgress(inputStream, outputStream, contentLength, onProgress, isCancelled)
            }
            return file.absolutePath
        } catch (error: Throwable) {
            runCatching { file.delete() }.let { }
            throw error
        }
    }

    private fun copyWithProgress(
        inputStream: java.io.InputStream,
        outputStream: java.io.OutputStream,
        contentLength: Long,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val buffer = ByteArray(8192)
        var bytesRead: Int
        var totalBytesRead = 0L
        var lastProgress = -1f

        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            if (isCancelled()) {
                throw IOException("已取消下载")
            }
            outputStream.write(buffer, 0, bytesRead)
            totalBytesRead += bytesRead

            if (contentLength > 0) {
                val progress = (totalBytesRead.toFloat() / contentLength).coerceIn(0f, 1f)
                if (progress - lastProgress >= 0.01f) {
                    lastProgress = progress
                    onProgress(progress)
                }
            } else {
                onProgress(-1f)
            }
        }

        outputStream.flush()
        onProgress(1f)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun getUniqueDisplayName(
        context: Context,
        resolver: android.content.ContentResolver,
        fileName: String
    ): String {
        val (base, ext) = splitDownloadFileName(fileName)
        var candidate = fileName
        var index = 1
        while (index <= 36 && murexideDownloadDisplayNameExists(context, resolver, candidate)) {
            candidate = "$base($index)$ext"
            index++
        }
        return if (murexideDownloadDisplayNameExists(context, resolver, candidate)) {
            "${base}_${System.currentTimeMillis()}$ext"
        } else {
            candidate
        }
    }

    fun openFile(context: Context, filePathOrUri: String, fileName: String) {
        try {
            val uri = if (filePathOrUri.startsWith("content://")) {
                filePathOrUri.toUri()
            } else {
                val file = File(filePathOrUri)
                if (!file.exists()) {
                    return
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                } else {
                    Uri.fromFile(file)
                }
            }

            val mimeType = resolveMimeTypeFromFileName(fileName) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
