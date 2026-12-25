package com.juhao.murexide.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.juhao.murexide.ui.webview.WebViewActivity

object BrowserLauncher {
    fun open(context: Context, url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        if (UrlSchemeHandler.isYunhuScheme(trimmed)) {
            UrlSchemeHandler.handle(context, trimmed)
            return
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            WebViewActivity.start(context, trimmed)
            return
        }
        openExternal(context, trimmed)
    }

    fun openExternal(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "无法打开链接：没有可处理该链接的应用", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
        }
    }
}
