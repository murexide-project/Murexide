package com.juhao.murexide.utils

import android.Manifest
import android.app.Activity
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteConstraintException
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

internal const val MUREXIDE_DOWNLOAD_DIRECTORY = "Murexide"
internal const val LEGACY_STORAGE_PERMISSION_REQUEST_CODE = 0x4D55
private const val MAX_NUMBERED_DOWNLOAD_ATTEMPTS = 36
private const val MAX_TIMESTAMP_FALLBACK_ATTEMPTS = 6
// Reserve room for MediaProvider's ".pending-<ts>-" prefix (~22 bytes), "(99)" suffix, and extension
private const val MAX_STEM_UTF8_BYTES = 160

internal fun murexideDownloadRelativePath(): String =
    "${Environment.DIRECTORY_DOWNLOADS}/$MUREXIDE_DOWNLOAD_DIRECTORY/"

private fun murexideDownloadRelativePathWithoutSlash(): String =
    "${Environment.DIRECTORY_DOWNLOADS}/$MUREXIDE_DOWNLOAD_DIRECTORY"

internal fun requiresLegacyWritePermission(
    sdkInt: Int,
    permissionGranted: Boolean
): Boolean = sdkInt <= Build.VERSION_CODES.P && !permissionGranted

internal fun hasLegacyWritePermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED
}

internal fun requiresLegacyWritePermission(context: Context): Boolean =
    requiresLegacyWritePermission(Build.VERSION.SDK_INT, hasLegacyWritePermission(context))

@Suppress("DEPRECATION")
internal fun legacyMurexideDownloadDirectory(context: Context): File {
    val publicDownloads = Environment.getExternalStoragePublicDirectory(
        Environment.DIRECTORY_DOWNLOADS
    )
    val baseDirectory = publicDownloads ?: context.getExternalFilesDir(null) ?: context.filesDir
    return File(baseDirectory, MUREXIDE_DOWNLOAD_DIRECTORY)
}

internal fun downloadedMediaFileName(
    sourceFile: File,
    isVideo: Boolean,
    mimeType: String?
): String {
    val extension = MimeTypeMap.getSingleton()
        .getExtensionFromMimeType(mimeType.orEmpty().lowercase())
        ?.takeIf { it.isNotBlank() }
        ?: sourceFile.extension.takeIf { it.isNotBlank() }
        ?: if (isVideo) "mp4" else "jpg"
    val prefix = if (isVideo) "video" else "image"
    return "${prefix}_${System.currentTimeMillis()}.$extension"
}

internal fun sanitizeAndCapDownloadFileName(rawFileName: String): String {
    val leafName = rawFileName
        .replace('\\', '/')
        .substringAfterLast('/')
        .trim()

    val cleaned = buildString(leafName.length) {
        leafName.forEach { ch ->
            val isInvalid = ch.code < 32 || ch.code == 127 || ch in "<>:\"/\\|?*"
            append(if (isInvalid) '_' else ch)
        }
    }.trim().trimStart('.').trimEnd('.', ' ')

    val nonBlank = cleaned.ifBlank { "download" }
    val (rawStem, rawExt) = splitDownloadFileName(nonBlank)
    val safeExt = if (rawExt.length <= 24) rawExt else rawExt.take(24)
    val cappedStem = trimToMaxUtf8Bytes(rawStem.ifBlank { "download" }, MAX_STEM_UTF8_BYTES)
        .trimEnd('.', ' ')
        .ifBlank { "download" }
    return "$cappedStem$safeExt"
}

internal fun splitDownloadFileName(fileName: String): Pair<String, String> {
    val dotIndex = fileName.lastIndexOf('.')
    return if (dotIndex > 0 && dotIndex < fileName.length - 1) {
        fileName.substring(0, dotIndex) to fileName.substring(dotIndex)
    } else {
        fileName to ""
    }
}

private fun trimToMaxUtf8Bytes(input: String, maxBytes: Int): String {
    if (input.toByteArray(Charsets.UTF_8).size <= maxBytes) return input
    val sb = StringBuilder()
    var usedBytes = 0
    var i = 0
    while (i < input.length) {
        val codePoint = input.codePointAt(i)
        val charCount = Character.charCount(codePoint)
        val chunk = input.substring(i, i + charCount)
        val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size
        if (usedBytes + chunkBytes > maxBytes) break
        sb.append(chunk)
        usedBytes += chunkBytes
        i += charCount
    }
    return sb.toString()
}

internal fun buildNumberedDownloadName(fileName: String, collisionIndex: Int): String {
    if (collisionIndex <= 0) return fileName
    val (stem, ext) = splitDownloadFileName(fileName)
    return "$stem($collisionIndex)$ext"
}

private fun buildTimestampFallbackDownloadName(fileName: String, attempt: Int): String {
    val (stem, ext) = splitDownloadFileName(fileName)
    val shortStem = trimToMaxUtf8Bytes(stem, 120).ifBlank { "download" }
    val token = if (attempt == 0) {
        System.currentTimeMillis().toString()
    } else {
        "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
    }
    return "${shortStem}_$token$ext"
}

internal class LegacyStoragePermissionRequiredException : IOException("需要存储权限")

/**
 * Activities that host a download UI can implement this to resume a download
 * after the legacy storage permission result is delivered.
 */
internal interface LegacyStoragePermissionRequester {
    fun requestLegacyStoragePermission(onResult: (Boolean) -> Unit)
}

internal fun requestLegacyStoragePermission(
    activity: Activity,
    onResult: (Boolean) -> Unit
) {
    if (!requiresLegacyWritePermission(activity)) {
        onResult(true)
        return
    }

    val requester = activity as? LegacyStoragePermissionRequester
    if (requester != null) {
        val request = {
            requester.requestLegacyStoragePermission(onResult)
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            request()
        } else {
            activity.runOnUiThread(request)
        }
        return
    }

    activity.runOnUiThread {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            LEGACY_STORAGE_PERMISSION_REQUEST_CODE
        )
        onResult(false)
    }
}

internal fun saveMediaFileToDownloads(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String?
): String {
    if (!sourceFile.isFile) throw IOException("下载源文件不可用")
    val safeName = sanitizeAndCapDownloadFileName(displayName)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveMediaFileWithMediaStore(context, sourceFile, safeName, mimeType)
    } else {
        saveMediaFileLegacy(context, sourceFile, safeName, mimeType)
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun saveMediaFileWithMediaStore(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String?
): String {
    val resolver = context.contentResolver
    val uri = insertPendingMurexideDownload(context, displayName, mimeType)
    try {
        resolver.openOutputStream(uri)?.use { output ->
            FileInputStream(sourceFile).use { input ->
                input.copyTo(output)
            }
            output.flush()
        } ?: throw IOException("无法写入下载文件")

        val published = ContentValues().apply {
            put(MediaStore.MediaColumns.IS_PENDING, 0)
        }
        if (resolver.update(uri, published, null, null) <= 0) {
            throw IOException("无法发布下载文件")
        }
        return uri.toString()
    } catch (error: Throwable) {
        runCatching { resolver.delete(uri, null, null) }.let { }
        throw error
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
internal fun insertPendingMurexideDownload(
    context: Context,
    rawDisplayName: String,
    explicitMimeType: String? = null
): Uri {
    val resolver = context.contentResolver
    val safeName = sanitizeAndCapDownloadFileName(rawDisplayName)
    val resolvedMime = explicitMimeType?.takeIf { it.isNotBlank() }
        ?: resolveMimeTypeFromFileName(safeName)

    var lastCollision: Throwable? = null

    // Stage 1: Clean numbered candidates name.ext, name(1).ext, ...
    for (collisionIndex in 0 until MAX_NUMBERED_DOWNLOAD_ATTEMPTS) {
        val candidate = buildNumberedDownloadName(safeName, collisionIndex)
        if (murexideDownloadDisplayNameExists(context, resolver, candidate)) {
            continue
        }
        tryInsertPendingCandidate(resolver, candidate, resolvedMime)
            .onSuccess { return it }
            .onFailure { err ->
                if (!err.isMediaStorePathCollision()) throw err
                lastCollision = err
            }
    }

    // Stage 2: Fresh timestamped stem bypasses MediaProvider's 32-file prefix bucket & cross-UID leftovers
    for (attempt in 0 until MAX_TIMESTAMP_FALLBACK_ATTEMPTS) {
        val candidate = buildTimestampFallbackDownloadName(safeName, attempt)
        if (murexideDownloadDisplayNameExists(context, resolver, candidate)) {
            continue
        }
        // Also retry without explicit MIME on later fallback attempts in case MimeUtils rejected extension pairing
        val mimeToUse = if (attempt < MAX_TIMESTAMP_FALLBACK_ATTEMPTS / 2) resolvedMime else null
        tryInsertPendingCandidate(resolver, candidate, mimeToUse)
            .onSuccess { return it }
            .onFailure { err ->
                if (!err.isMediaStorePathCollision()) throw err
                lastCollision = err
            }
    }

    throw IOException("无法创建不重名的下载文件", lastCollision)
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun tryInsertPendingCandidate(
    resolver: ContentResolver,
    candidateDisplayName: String,
    mimeType: String?
): Result<Uri> {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, candidateDisplayName)
        mimeType?.takeIf { it.isNotBlank() }?.let {
            put(MediaStore.MediaColumns.MIME_TYPE, it)
        }
        put(MediaStore.MediaColumns.RELATIVE_PATH, murexideDownloadRelativePath())
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    return try {
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            Result.success(uri)
        } else if (mimeType != null) {
            // Retry without explicit MIME_TYPE if MediaProvider returned null due to MIME mismatch
            values.remove(MediaStore.MediaColumns.MIME_TYPE)
            val fallbackUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return Result.failure(IOException("无法创建下载条目"))
            Result.success(fallbackUri)
        } else {
            Result.failure(IOException("无法创建下载条目"))
        }
    } catch (error: RuntimeException) {
        if (mimeType != null && error.isMediaStorePathCollision()) {
            // If MIME/extension pairing caused buildUniqueFile failure, immediately test without MIME_TYPE once
            try {
                values.remove(MediaStore.MediaColumns.MIME_TYPE)
                val fallbackUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (fallbackUri != null) {
                    return Result.success(fallbackUri)
                }
            } catch (_: RuntimeException) {
                // Fall through to report collision so caller advances candidate name
            }
        }
        Result.failure(error)
    }
}

internal fun resolveMimeTypeFromFileName(fileName: String): String? {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext.isEmpty()) return null
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
}

@RequiresApi(Build.VERSION_CODES.Q)
internal fun murexideDownloadDisplayNameExists(
    context: Context,
    resolver: ContentResolver,
    displayName: String
): Boolean {
    // 1. Filesystem visibility pre-check (catches files from previous app installs or file managers)
    val existsOnDisk = runCatching {
        val dir = legacyMurexideDownloadDirectory(context)
        File(dir, displayName).exists()
    }.getOrDefault(false)
    if (existsOnDisk) return true

    // 2. MediaStore query matching both trailing-slash and non-slash RELATIVE_PATH forms
    val projection = arrayOf(MediaStore.MediaColumns._ID)
    val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
        "(${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?)"
    val args = arrayOf(
        displayName,
        murexideDownloadRelativePath(),
        murexideDownloadRelativePathWithoutSlash()
    )
    return runCatching {
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            null
        )?.use { cursor ->
            cursor.moveToFirst()
        } ?: false
    }.getOrDefault(false)
}

private fun saveMediaFileLegacy(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String?
): String {
    if (requiresLegacyWritePermission(context)) {
        throw LegacyStoragePermissionRequiredException()
    }

    val directory = legacyMurexideDownloadDirectory(context)
    if (!directory.exists() && !directory.mkdirs()) {
        throw IOException("无法创建下载目录")
    }

    val target = createUniqueLegacyDownloadFile(directory, displayName)
    try {
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(target.absolutePath),
            arrayOf(mimeType),
            null
        )
        return target.absolutePath
    } catch (error: Throwable) {
        runCatching { target.delete() }.let { }
        throw error
    }
}

internal fun createUniqueLegacyDownloadFile(directory: File, rawDisplayName: String): File {
    val safeName = sanitizeAndCapDownloadFileName(rawDisplayName)
    repeat(MAX_NUMBERED_DOWNLOAD_ATTEMPTS) { collisionIndex ->
        val candidate = File(directory, buildNumberedDownloadName(safeName, collisionIndex))
        if (!candidate.exists() && runCatching { candidate.createNewFile() }.getOrDefault(false)) {
            return candidate
        }
    }
    repeat(MAX_TIMESTAMP_FALLBACK_ATTEMPTS) { attempt ->
        val candidate = File(directory, buildTimestampFallbackDownloadName(safeName, attempt))
        if (!candidate.exists() && runCatching { candidate.createNewFile() }.getOrDefault(false)) {
            return candidate
        }
    }
    throw IOException("无法创建不重名的下载文件")
}

internal fun Throwable.isMediaStorePathCollision(): Boolean {
    var current: Throwable? = this
    while (current != null) {
        val message = current.message.orEmpty()
        if (current is SQLiteConstraintException &&
            message.contains("files._data", ignoreCase = true)
        ) {
            return true
        }
        if (message.contains("UNIQUE constraint failed", ignoreCase = true) ||
            message.contains("Failed to build unique file", ignoreCase = true) ||
            message.contains("File exists", ignoreCase = true) ||
            message.contains("already exists", ignoreCase = true)
        ) {
            return true
        }
        current = current.cause
    }
    return false
}
