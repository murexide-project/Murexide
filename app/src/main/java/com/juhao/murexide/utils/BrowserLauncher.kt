package com.juhao.murexide.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.juhao.murexide.ui.community.detail.PostDetailActivity
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import com.juhao.murexide.ui.webview.WebViewActivity

object BrowserLauncher {
    fun open(context: Context, url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return
        if (openInApp(context, trimmed)) return
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            WebViewActivity.start(context, trimmed)
            return
        }
        openExternal(context, trimmed)
    }

    fun openInApp(context: Context, url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return false
        if (UrlSchemeHandler.isYunhuScheme(trimmed)) {
            UrlSchemeHandler.handle(context, trimmed)
            return true
        }
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val path = uri.path.orEmpty()
        if (host == "yhfx.jwznb.com" && path.startsWith("/share")) {
            val key = uri.getQueryParameter("key")
            val ts = uri.getQueryParameter("ts")
            if (key.isNullOrEmpty() || ts.isNullOrEmpty()) return false
            val intent = Intent(context, ConversationDetailActivity::class.java).apply {
                data = uri
                putExtra("share_key", key)
                putExtra("share_ts", ts)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            return true
        }
        if ((host == "www.yhchat.com" || host == "yhchat.com") && path.startsWith("/c/p/")) {
            val postId = path.removePrefix("/c/p/").substringBefore("/").toIntOrNull()
            if (postId != null && postId > 0) {
                PostDetailActivity.start(context, postId)
                return true
            }
        }
        return false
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
