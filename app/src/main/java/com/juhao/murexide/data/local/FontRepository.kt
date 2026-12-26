package com.juhao.murexide.data.local

import android.content.ContentResolver
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.io.File

class FontRepository(private val context: Context) {

    private val fontDir: File
        get() = File(context.filesDir, "fonts").apply { if (!exists()) mkdirs() }

    fun listFonts(): List<String> =
        fontDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".ttf", true) || file.name.endsWith(".otf", true))
        }?.map { it.name }?.sorted() ?: emptyList()

    fun fontFile(fileName: String): File? =
        fileName.takeIf { it.isNotBlank() && !it.contains("/") && !it.contains("\\") }
            ?.let { File(fontDir, it) }
            ?.takeIf { it.isFile }

    fun saveFont(uri: Uri): String? {
        val rawName = (
            context.contentResolver.getFileName(uri)
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "font"
            ).sanitizeFileName()
        if (rawName.isBlank()) return null
        val extension = when (context.contentResolver.getType(uri)) {
            "font/otf", "application/x-font-otf", "application/x-font-opentype" -> ".otf"
            else -> ".ttf"
        }
        val fileName = if (rawName.endsWith(".ttf", true) || rawName.endsWith(".otf", true)) {
            rawName
        } else {
            rawName + extension
        }
        val uniqueName = uniqueFileName(fileName)
        val target = File(fontDir, uniqueName)
        val temp = File(fontDir, ".importing.tmp")
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                temp.outputStream().use { out -> source.copyTo(out) }
            }
            if (temp.length() == 0L) return null
            Typeface.createFromFile(temp)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            uniqueName
        } catch (_: Exception) {
            target.delete()
            null
        } finally {
            temp.delete()
        }
    }

    fun deleteFont(fileName: String): Boolean = fontFile(fileName)?.delete() ?: false

    fun fontFamily(fileName: String): FontFamily? {
        val file = fontFile(fileName) ?: return null
        return FontFamily(Font(file, weight = FontWeight.Normal, style = FontStyle.Normal))
    }

    private fun uniqueFileName(fileName: String): String {
        if (!File(fontDir, fileName).exists()) return fileName
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var index = 2
        var candidate = "${base}_$index$extension"
        while (File(fontDir, candidate).exists()) {
            index++
            candidate = "${base}_$index$extension"
        }
        return candidate
    }
}

private fun ContentResolver.getFileName(uri: Uri): String? {
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
    return try {
        query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}

private fun String.sanitizeFileName(): String =
    replace(Regex("[^\\w.\\-()（）\\u4e00-\\u9fa5]"), "_").take(80)
