package com.juhao.murexide.utils

import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ResolvedWebDownload(
    val fileName: String,
    /**
     * Safe MIME type to pass to [android.app.DownloadManager.Request.setMimeType].
     * When `null`, callers MUST omit `setMimeType(...)` so Android DownloadManager
     * does not forcibly append `.bin` for generic `application/octet-stream` or
     * unknown/custom extensions.
     */
    val safeMimeType: String?
)

object WebDownloadFileResolver {

    private val GENERIC_MIME_TYPES = setOf(
        "application/octet-stream",
        "binary/octet-stream",
        "application/binary",
        "application/force-download",
        "application/x-download",
        "application/download",
        "application/unknown",
        "unknown/unknown",
        "*/*"
    )

    private val FILENAME_STAR_REGEX = Regex(
        """filename\*\s*=\s*(?:UTF-8|utf-8)?'[^']*'([^;\r\n]+)""",
        RegexOption.IGNORE_CASE
    )
    private val FILENAME_QUOTED_REGEX = Regex(
        """(?:^|[;\s])filename\s*=\s*"([^"\r\n]+)"""",
        RegexOption.IGNORE_CASE
    )
    private val FILENAME_UNQUOTED_REGEX = Regex(
        """(?:^|[;\s])filename\s*=\s*([^;\r\n"]+)""",
        RegexOption.IGNORE_CASE
    )

    private val QUERY_FILENAME_KEYS = listOf(
        "attname",
        "filename",
        "file_name",
        "fileName",
        "file",
        "name",
        "download",
        "dlname"
    )

    private val EXTENSION_TO_MIME = mapOf(
        "apk" to "application/vnd.android.package-archive",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "bz2" to "application/x-bzip2",
        "xz" to "application/x-xz",
        "pdf" to "application/pdf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "json" to "application/json",
        "xml" to "application/xml",
        "csv" to "text/csv",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "application/javascript",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "svg" to "image/svg+xml",
        "ico" to "image/x-icon",
        "heic" to "image/heic",
        "avif" to "image/avif",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "flac" to "audio/flac",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "mp4" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "epub" to "application/epub+zip",
        "ttf" to "font/ttf",
        "otf" to "font/otf",
        "woff" to "font/woff",
        "woff2" to "font/woff2"
    )

    private val MIME_TO_EXTENSION = mapOf(
        "application/vnd.android.package-archive" to "apk",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/vnd.rar" to "rar",
        "application/x-rar-compressed" to "rar",
        "application/x-7z-compressed" to "7z",
        "application/gzip" to "gz",
        "application/pdf" to "pdf",
        "application/json" to "json",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "text/csv" to "csv",
        "text/html" to "html",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "audio/mpeg" to "mp3",
        "audio/ogg" to "ogg",
        "audio/wav" to "wav",
        "audio/flac" to "flac",
        "audio/mp4" to "m4a",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "video/x-matroska" to "mkv",
        "application/epub+zip" to "epub"
    )

    fun resolve(
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): ResolvedWebDownload {
        val normalizedMime = normalizeMimeType(mimeType)
        val uri = runCatching { Uri.parse(url) }.getOrNull()

        val fromHeader = extractFromContentDisposition(contentDisposition)
        val fromQuery = uri?.let(::extractFromQuery)
        val fromPath = uri?.let(::extractFromPath)

        var candidate = listOfNotNull(fromHeader, fromQuery, fromPath)
            .firstOrNull { it.isNotBlank() }

        if (candidate.isNullOrBlank()) {
            val guessed = runCatching {
                URLUtil.guessFileName(url, contentDisposition, normalizedMime)
            }.getOrNull()
            candidate = guessed?.let(::sanitizeFileName)
                ?.takeUnless { it.equals("downloadfile.bin", ignoreCase = true) }
        }

        var fileName = sanitizeFileName(candidate.orEmpty())
        if (fileName.isBlank()) {
            fileName = "download_${System.currentTimeMillis()}"
        }

        // Strip erroneous trailing ".bin" if the server actually gave a real extension before it
        if (fileName.endsWith(".bin", ignoreCase = true) && !isExplicitBinRequest(fromHeader, fromQuery, fromPath)) {
            val withoutBin = fileName.dropLast(4)
            if (extractExtension(withoutBin) != null) {
                fileName = withoutBin
            }
        }

        var extension = extractExtension(fileName)
        if (extension == null && normalizedMime != null && !isGenericMime(normalizedMime)) {
            val inferredExt = extensionFromMime(normalizedMime)
            if (!inferredExt.isNullOrBlank() && !inferredExt.equals("bin", ignoreCase = true)) {
                fileName = "$fileName.$inferredExt"
                extension = inferredExt
            }
        }

        val safeMimeType = resolveSafeMimeType(
            extension = extension,
            normalizedMime = normalizedMime
        )

        return ResolvedWebDownload(
            fileName = fileName,
            safeMimeType = safeMimeType
        )
    }

    fun resolveSafeMimeTypeForName(
        fileName: String,
        originalMimeType: String?
    ): String? {
        val sanitized = sanitizeFileName(fileName)
        val extension = extractExtension(sanitized)
        val normalizedMime = normalizeMimeType(originalMimeType)
        return resolveSafeMimeType(extension = extension, normalizedMime = normalizedMime)
    }

    fun sanitizeFileName(raw: String): String {
        val trimmed = raw.trim().trim('"', '\'')
        if (trimmed.isBlank()) return ""
        val leaf = trimmed
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        val cleaned = buildString(leaf.length) {
            for (ch in leaf) {
                when {
                    ch.code < 0x20 || ch == '\u007F' -> Unit
                    ch in setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|') -> append('_')
                    else -> append(ch)
                }
            }
        }.trim().trimStart('.')
        return cleaned.take(180)
    }

    private fun extractFromContentDisposition(contentDisposition: String?): String? {
        if (contentDisposition.isNullOrBlank()) return null

        FILENAME_STAR_REGEX.find(contentDisposition)?.groupValues?.getOrNull(1)?.let { encoded ->
            val decoded = percentDecodeUtf8(encoded.trim().trim('"'))
            val sanitized = sanitizeFileName(decoded)
            if (sanitized.isNotBlank()) return sanitized
        }

        val rawName = FILENAME_QUOTED_REGEX.find(contentDisposition)?.groupValues?.getOrNull(1)
            ?: FILENAME_UNQUOTED_REGEX.find(contentDisposition)?.groupValues?.getOrNull(1)
            ?: return null

        val recovered = recoverEncodedFilename(rawName.trim())
        return sanitizeFileName(recovered).takeIf { it.isNotBlank() }
    }

    private fun extractFromQuery(uri: Uri): String? {
        val responseCd = runCatching {
            uri.getQueryParameter("response-content-disposition")
                ?: uri.getQueryParameter("rscd")
        }.getOrNull()
        if (!responseCd.isNullOrBlank()) {
            extractFromContentDisposition(responseCd)?.let { return it }
            extractFromContentDisposition(percentDecodeUtf8(responseCd))?.let { return it }
        }

        for (key in QUERY_FILENAME_KEYS) {
            val value = runCatching { uri.getQueryParameter(key) }.getOrNull()
            if (!value.isNullOrBlank()) {
                val decoded = recoverEncodedFilename(value)
                val sanitized = sanitizeFileName(decoded)
                if (sanitized.isNotBlank()) return sanitized
            }
        }
        return null
    }

    private fun extractFromPath(uri: Uri): String? {
        val segment = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return null
        val decoded = recoverEncodedFilename(segment)
        val sanitized = sanitizeFileName(decoded)
        if (sanitized.isBlank()) return null
        // Avoid generic endpoint names without extension when a better guess might exist,
        // unless it actually has a file extension.
        val hasExt = extractExtension(sanitized) != null
        val lower = sanitized.lowercase(Locale.US)
        if (!hasExt && lower in setOf("download", "file", "get", "export", "attachment", "index", "api")) {
            return null
        }
        return sanitized
    }

    private fun recoverEncodedFilename(raw: String): String {
        val percentDecoded = if (raw.contains('%')) percentDecodeUtf8(raw) else raw
        // Recover ISO-8859-1 mojibake UTF-8 bytes commonly returned by servers in Content-Disposition
        if (percentDecoded.all { it.code <= 0xFF } && percentDecoded.any { it.code >= 0x80 }) {
            val bytes = percentDecoded.toByteArray(StandardCharsets.ISO_8859_1)
            val utf8 = String(bytes, StandardCharsets.UTF_8)
            if (!utf8.contains('\uFFFD') && utf8 != percentDecoded) {
                return utf8
            }
        }
        return percentDecoded
    }

    private fun percentDecodeUtf8(input: String): String {
        val safePlus = input.replace("+", "%2B")
        return runCatching {
            URLDecoder.decode(safePlus, StandardCharsets.UTF_8.name())
        }.getOrDefault(input)
    }

    private fun normalizeMimeType(mimeType: String?): String? {
        return mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() }
    }

    private fun isGenericMime(mimeType: String): Boolean {
        return mimeType in GENERIC_MIME_TYPES
    }

    private fun isExplicitBinRequest(vararg sources: String?): Boolean {
        return sources.any { !it.isNullOrBlank() && it.endsWith(".bin", ignoreCase = true) }
    }

    private fun extractExtension(fileName: String): String? {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= fileName.lastIndex) return null
        val ext = fileName.substring(dotIndex + 1).lowercase(Locale.US)
        if (ext.length !in 1..12) return null
        if (!ext.all { it.isLetterOrDigit() }) return null
        return ext
    }

    private fun extensionFromMime(mimeType: String): String? {
        return MIME_TO_EXTENSION[mimeType]
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
    }

    private fun mimeFromExtension(extension: String): String? {
        return EXTENSION_TO_MIME[extension]
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    }

    private fun resolveSafeMimeType(
        extension: String?,
        normalizedMime: String?
    ): String? {
        if (extension != null) {
            val fromExt = mimeFromExtension(extension)
            if (!fromExt.isNullOrBlank() && !isGenericMime(fromExt)) {
                return fromExt
            }
            if (normalizedMime != null && !isGenericMime(normalizedMime)) {
                val expectedExt = extensionFromMime(normalizedMime)
                if (expectedExt != null && expectedExt.equals(extension, ignoreCase = true)) {
                    return normalizedMime
                }
            }
            // Extension has no standard Android MIME mapping (e.g. .lua, .mrpack, .7z on older OS):
            // return null so DownloadManager keeps the exact filename instead of appending ".bin".
            return null
        }

        return normalizedMime?.takeUnless(::isGenericMime)
    }
}
