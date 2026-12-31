package com.juhao.murexide.utils

import android.content.Context
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

private const val BUILD_RELEASE_PREFIX = "Murexide CI "

data class UpdateInfo(
    val version: String = "",
    val releaseUrl: String = "",
    val isPreRelease: Boolean = false,
    val shouldUpdate: Boolean = false
)

suspend fun checkForUpdateWithDetails(
    context: Context,
    owner: String = "murexide-project",
    repo: String = "Murexide",
    includeBuilds: Boolean = false
): UpdateInfo = withContext(Dispatchers.IO) {
    try {
        val currentInfo = context.getAppVersionInfo()
        val isSnapshot = currentInfo.isSnapShotVersion
        val currentBaseVersion = currentInfo.baseVersion
        val currentCommit = currentInfo.commitHash

        val client = NetworkClient.okHttpClient

        val url = if (includeBuilds) {
            "https://api.github.com/repos/$owner/$repo/releases?per_page=100"
        } else {
            "https://api.github.com/repos/$owner/$repo/releases/latest"
        }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Murexide")
            .build()

        val body = client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body.string() else null
        } ?: return@withContext UpdateInfo()

        val targetRelease = if (includeBuilds) {
            parseAllReleases(body)
                .filter { release ->
                    !release.isDraft &&
                        release.name.startsWith(BUILD_RELEASE_PREFIX) &&
                        release.name.removePrefix(BUILD_RELEASE_PREFIX).trim().contains('.')
                }
                .maxByOrNull { it.publishedAt }
        } else {
            parseReleaseInfo(body)?.takeUnless { release ->
                release.isPreRelease ||
                    release.isDraft ||
                    (release.version.contains("-") && !release.version.startsWith("v"))
            }
        }

        if (targetRelease == null) return@withContext UpdateInfo()

        val latestVersion = targetRelease.version
        val releaseUrl = targetRelease.url
        val buildVersion = if (includeBuilds) {
            targetRelease.name.removePrefix(BUILD_RELEASE_PREFIX).trim()
        } else {
            ""
        }
        val latestBaseVersion = if (includeBuilds) {
            buildVersion.substringBeforeLast('.', buildVersion)
        } else {
            latestVersion.removePrefix("v").substringBefore("-")
        }
        val latestCommit = if (includeBuilds) {
            buildVersion.substringAfterLast('.', "")
        } else {
            ""
        }

        val shouldUpdate = when {
            includeBuilds && isSnapshot ->
                currentCommit.isNotEmpty() && latestCommit.isNotEmpty() && currentCommit != latestCommit
            includeBuilds ->
                compareVersion(latestBaseVersion, currentInfo.versionName) > 0
            isSnapshot ->
                compareVersion(latestBaseVersion, currentBaseVersion) >= 0
            else ->
                compareVersion(latestVersion, currentInfo.versionName) > 0
        }

        UpdateInfo(
            version = if (includeBuilds) buildVersion else latestVersion,
            releaseUrl = releaseUrl,
            isPreRelease = includeBuilds,
            shouldUpdate = shouldUpdate
        )
    } catch (e: Exception) {
        e.printStackTrace()
        UpdateInfo()
    }
}

private fun parseAllReleases(json: String): List<ReleaseData> = try {
    val array = JSONArray(json)
    (0 until array.length()).mapNotNull { index ->
        array.optJSONObject(index)?.let(::parseRelease)
    }
} catch (_: Exception) {
    emptyList()
}

private fun parseReleaseInfo(json: String): ReleaseData? = try {
    parseRelease(JSONObject(json))
} catch (_: Exception) {
    null
}

private fun parseRelease(json: JSONObject): ReleaseData {
    val tagName = json.optString("tag_name")
    return ReleaseData(
        name = json.optString("name").ifBlank { tagName },
        version = tagName,
        url = json.optString("html_url"),
        isPreRelease = json.optBoolean("prerelease", false),
        isDraft = json.optBoolean("draft", false),
        publishedAt = json.optString("published_at").ifBlank { json.optString("created_at") }
    )
}

private data class ReleaseData(
    val name: String,
    val version: String,
    val url: String,
    val isPreRelease: Boolean,
    val isDraft: Boolean,
    val publishedAt: String = ""
)

private fun compareVersion(v1: String, v2: String): Int {
    val cleanV1 = v1.removePrefix("v").substringBefore("-")
    val cleanV2 = v2.removePrefix("v").substringBefore("-")
    
    val parts1 = cleanV1.split(".").map { it.toIntOrNull() ?: 0 }
    val parts2 = cleanV2.split(".").map { it.toIntOrNull() ?: 0 }
    
    for (i in 0 until maxOf(parts1.size, parts2.size)) {
        val num1 = parts1.getOrNull(i) ?: 0
        val num2 = parts2.getOrNull(i) ?: 0
        if (num1 != num2) return if (num1 > num2) 1 else -1
    }
    return 0
}
