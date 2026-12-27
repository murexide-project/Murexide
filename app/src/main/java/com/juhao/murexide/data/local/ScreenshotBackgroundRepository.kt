package com.juhao.murexide.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File

class ScreenshotBackgroundRepository(private val context: Context) {

    private val directory: File
        get() = File(context.filesDir, "screenshot_backgrounds").apply { if (!exists()) mkdirs() }

    fun file(path: String?): File? {
        if (path.isNullOrBlank()) return null
        return try {
            val resolved = File(path).canonicalFile
            val base = directory.canonicalFile
            resolved.takeIf { it.parentFile == base && it.isFile && it.length() > 0L }
        } catch (_: Exception) {
            null
        }
    }

    fun save(uri: Uri): String? {
        val temp = File(directory, ".importing_screenshot_background.tmp")
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                temp.outputStream().use { output -> source.copyTo(output) }
            }
            if (temp.length() == 0L) return null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.absolutePath, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return null
            val extension = MimeTypeMap.getSingleton()
                .getExtensionFromMimeType(options.outMimeType)
                ?.takeIf { it.isNotBlank() }
                ?: "img"
            val target = File(directory, "screenshot_background_${System.currentTimeMillis()}.$extension")
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            directory.listFiles { file ->
                file.isFile && file.name.startsWith("screenshot_background_") && file.name != target.name
            }?.forEach { it.delete() }
            target.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            temp.delete()
        }
    }
}
