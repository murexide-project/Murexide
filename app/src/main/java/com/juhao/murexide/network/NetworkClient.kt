package com.juhao.murexide.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

object NetworkClient {
    @Volatile
    internal var customBaseUrl = ""

    val BASE_URL: String
        get() = customBaseUrl.ifBlank { "https://chat-go.jwzhd.com" }

    val webSocketUrl: String
        get() = customBaseUrl.takeIf { it.isNotBlank() }
            ?.let { "ws${it.removePrefix("http")}/ws" }
            ?: "wss://chat-ws-go.jwzhd.com/ws"

    fun parseBaseUrl(input: String, https: Boolean): String? {
        if (input.isBlank()) return ""
        val address = input.trim().trimEnd('/')
        val authority = address.substringBefore('/')
        if (authority.isEmpty() || authority.endsWith(':') || address.contains("://") ||
            address.any { it.isWhitespace() || it in "@?#\\" }) return null
        val scheme = if (https) "https" else "http"
        val url = "$scheme://$address".toHttpUrlOrNull() ?: return null
        return "$scheme://$authority${url.encodedPath.trimEnd('/')}"
    }

    private fun allowsHttp(url: okhttp3.HttpUrl): Boolean {
        val base = customBaseUrl.toHttpUrlOrNull() ?: return false
        return !base.isHttps && url.host == base.host && url.port == base.port &&
            url.encodedPath.startsWith(base.encodedPath.trimEnd('/') + "/")
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .followSslRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request()
            if (!request.url.isHttps && !allowsHttp(request.url)) {
                throw IOException("仅自定义服务器可使用 HTTP")
            }
            chain.proceed(request)
        }
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
}
