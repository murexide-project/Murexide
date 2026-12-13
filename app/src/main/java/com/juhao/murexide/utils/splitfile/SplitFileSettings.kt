package com.juhao.murexide.utils.splitfile

import android.content.Context

object SplitFileSettings {
    const val CANARY = "canary"
    const val RICKKOBE = "yunhu-rickkobe"
    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("split_upload_settings", Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("enabled", value).apply()
    }
    fun protocol(context: Context) = prefs(context).getString("upload_protocol", CANARY)
        .takeIf { it == RICKKOBE } ?: CANARY
    fun setProtocol(context: Context, value: String) {
        require(value == CANARY || value == RICKKOBE)
        prefs(context).edit().putString("upload_protocol", value).apply()
    }
    fun thresholdMb(context: Context) = prefs(context).getInt("threshold_mb", 20).coerceIn(5, 40)
    fun thresholdBytes(context: Context) = thresholdMb(context) * 1024L * 1024
    fun setThresholdMb(context: Context, value: Int) {
        prefs(context).edit().putInt("threshold_mb", value.coerceIn(5, 40)).apply()
    }
    fun chunkMb(context: Context) = prefs(context).getInt("chunk_size_mb", 32).coerceIn(1, 40)
    fun setChunkMb(context: Context, value: Int) {
        prefs(context).edit().putInt("chunk_size_mb", value.coerceIn(1, 40)).apply()
    }
}
