package com.juhao.murexide.utils


import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long,
    val isSnapShotVersion: Boolean,
    val baseVersion: String,
    val commitHash: String
)

fun Context.getAppVersionInfo(): AppVersionInfo {
    val packageManager = packageManager
    val packageName = packageName
    return try {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        val versionName = packageInfo.versionName ?: "未知"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
        val normalizedVersion = versionName.removePrefix("v")
        val hyphenSnapshot = versionName.contains("-") && !versionName.startsWith("v")
        val dotParts = normalizedVersion.split(".")
        val dotSnapshot = !versionName.startsWith("v") && dotParts.size > 3
        val isSnapShotVersion = hyphenSnapshot || dotSnapshot
        val baseVersion = when {
            hyphenSnapshot -> normalizedVersion.substringBefore("-")
            dotSnapshot -> dotParts.dropLast(1).joinToString(".")
            else -> normalizedVersion
        }
        val commitHash = when {
            hyphenSnapshot -> normalizedVersion.substringAfterLast("-")
            dotSnapshot -> dotParts.last()
            else -> ""
        }
        AppVersionInfo(
            versionName = versionName,
            versionCode = versionCode,
            isSnapShotVersion = isSnapShotVersion,
            baseVersion = baseVersion,
            commitHash = commitHash
        )
    } catch (_: PackageManager.NameNotFoundException) {
        AppVersionInfo("未知", 0L, false, "", "")
    }
}
