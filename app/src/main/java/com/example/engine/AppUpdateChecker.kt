package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class AppReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String,
    val publishedAt: String?,
    val publishedAtMillis: Long? = null,
    val actionBuildNumber: Int?
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class LatestBuildPrompt(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String, val release: AppReleaseInfo? = null) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdateChecker {
    private const val REPO_SLUG = "soubhiksatpathi45-svg/DeloCraft"
    private const val API_LATEST_RELEASE = "https://api.github.com/repos/$REPO_SLUG/releases/latest"
    private const val DEFAULT_RELEASES_URL = "https://github.com/$REPO_SLUG/releases/latest"
    private const val DEFAULT_DIRECT_APK_URL = "https://github.com/$REPO_SLUG/releases/latest/download/app-debug.apk"
    private const val ALLOWED_URL_PREFIX = "https://github.com/$REPO_SLUG/"
    private const val PREFS_NAME = "delocraft_updates"
    private const val KEY_DISMISSED_TAG = "dismissed_tag"
    private const val KEY_ACKNOWLEDGED_BUILD = "acknowledged_build_number"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    private val json = Json { ignoreUnknownKeys = true }
    private val buildTagRegex = Regex("^debug-apk-build-(\\d+)-(\\d+)$", RegexOption.IGNORE_CASE)
    private val semverRegex = Regex("^v?(\\d+)\\.(\\d+)(?:\\.(\\d+))?.*$")

    @Volatile
    private var sessionAutoCheckCompleted = false

    fun shouldRunAutoCheckThisSession(): Boolean {
        if (sessionAutoCheckCompleted) return false
        sessionAutoCheckCompleted = true
        return true
    }

    internal fun resetSessionAutoCheckForTests() {
        sessionAutoCheckCompleted = false
    }

    suspend fun checkForUpdates(
        context: Context,
        currentVersionName: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val payload = fetchLatestReleaseJson()
            val release = parseReleaseJson(payload)
                ?: return@withContext UpdateCheckResult.Error("No published GitHub release found yet.")
            evaluateRelease(
                release = release,
                currentVersionName = currentVersionName,
                acknowledgedBuildNumber = getAcknowledgedBuildNumber(context),
                installedUpdateTimeMs = getInstalledAppUpdateTimeMs(context)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            UpdateCheckResult.Error("Couldn't reach GitHub. Check your internet connection and try again.")
        }
    }

    fun getDismissedTag(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_TAG, null)

    fun dismissTag(context: Context, tagName: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DISMISSED_TAG, tagName)
            .apply()
    }

    fun getAcknowledgedBuildNumber(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACKNOWLEDGED_BUILD, 0)

    fun acknowledgeBuild(context: Context, buildNumber: Int) {
        if (buildNumber <= 0) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_ACKNOWLEDGED_BUILD, buildNumber)
            .apply()
    }

    fun openSafeGitHubUrl(context: Context, url: String): Boolean {
        if (!isAllowedGitHubUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    internal fun isAllowedGitHubUrl(url: String): Boolean =
        url.startsWith(ALLOWED_URL_PREFIX)

    internal fun parseActionBuildNumber(tagName: String): Int? =
        buildTagRegex.matchEntire(tagName.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()

    internal fun parseIso8601UtcMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim()
            .replace(Regex("\\.\\d+"), "")
            .let { if (it.endsWith("+00:00")) it.dropLast(6) + "Z" else it }
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(normalized)?.time
        }.getOrNull()
    }

    internal fun getInstalledAppUpdateTimeMs(context: Context): Long? = runCatching {
        val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.lastUpdateTime.takeIf { it > 0L }
    }.getOrNull()

    /**
     * Returns > 0 if candidate is newer than current, 0 if equal, < 0 if older, or null if not semver.
     */
    internal fun compareSemanticVersions(candidate: String, current: String): Int? {
        val cMatch = semverRegex.matchEntire(candidate.trim()) ?: return null
        val curMatch = semverRegex.matchEntire(current.trim()) ?: return null
        val cParts = listOf(
            cMatch.groupValues[1].toIntOrNull() ?: 0,
            cMatch.groupValues[2].toIntOrNull() ?: 0,
            cMatch.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        )
        val curParts = listOf(
            curMatch.groupValues[1].toIntOrNull() ?: 0,
            curMatch.groupValues[2].toIntOrNull() ?: 0,
            curMatch.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        )
        for (i in 0..2) {
            if (cParts[i] != curParts[i]) return cParts[i].compareTo(curParts[i])
        }
        return 0
    }

    internal fun parseReleaseJson(rawJson: String): AppReleaseInfo? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (tagName.isEmpty()) return null
        val title = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { tagName }
        val notes = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawHtmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val releaseUrl = if (isAllowedGitHubUrl(rawHtmlUrl)) rawHtmlUrl else DEFAULT_RELEASES_URL
        val rawPublishedAt = obj["published_at"]?.jsonPrimitive?.contentOrNull?.trim()
        val publishedAt = rawPublishedAt?.take(10)
        val publishedAtMillis = parseIso8601UtcMillis(rawPublishedAt)

        var matchedApkUrl: String? = null
        val assets = obj["assets"] as? JsonArray
        if (assets != null) {
            for (elem in assets) {
                val assetObj = elem as? JsonObject ?: continue
                val assetName = assetObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val downloadUrl = assetObj["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (assetName.endsWith(".apk", ignoreCase = true) && isAllowedGitHubUrl(downloadUrl)) {
                    matchedApkUrl = downloadUrl
                    if (assetName.equals("app-debug.apk", ignoreCase = true)) break
                }
            }
        }

        return AppReleaseInfo(
            tagName = tagName,
            title = title,
            notes = notes,
            releaseUrl = releaseUrl,
            apkDownloadUrl = matchedApkUrl ?: DEFAULT_DIRECT_APK_URL,
            publishedAt = publishedAt,
            publishedAtMillis = publishedAtMillis,
            actionBuildNumber = parseActionBuildNumber(tagName)
        )
    }

    internal fun evaluateRelease(
        release: AppReleaseInfo,
        currentVersionName: String,
        acknowledgedBuildNumber: Int,
        installedUpdateTimeMs: Long? = null
    ): UpdateCheckResult {
        val semverCmp = compareSemanticVersions(release.tagName, currentVersionName)
        if (semverCmp != null) {
            return if (semverCmp > 0) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate(currentVersionName, release.tagName, release)
            }
        }

        val buildNum = release.actionBuildNumber
        if (buildNum != null && acknowledgedBuildNumber > 0 && buildNum <= acknowledgedBuildNumber) {
            return UpdateCheckResult.UpToDate(currentVersionName, release.tagName, release)
        }

        val publishedMs = release.publishedAtMillis
        if (publishedMs != null && installedUpdateTimeMs != null && installedUpdateTimeMs >= publishedMs) {
            return UpdateCheckResult.UpToDate(currentVersionName, release.tagName, release)
        }

        if (buildNum != null) {
            return when {
                acknowledgedBuildNumber > 0 && buildNum > acknowledgedBuildNumber ->
                    UpdateCheckResult.UpdateAvailable(release)
                publishedMs != null && installedUpdateTimeMs != null && publishedMs > installedUpdateTimeMs ->
                    UpdateCheckResult.UpdateAvailable(release)
                else -> UpdateCheckResult.LatestBuildPrompt(release)
            }
        }

        return if (!release.tagName.equals(currentVersionName, ignoreCase = true)) {
            UpdateCheckResult.LatestBuildPrompt(release)
        } else {
            UpdateCheckResult.UpToDate(currentVersionName, release.tagName, release)
        }
    }

    private fun fetchLatestReleaseJson(): String {
        val connection = (URL(API_LATEST_RELEASE).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "DeloCraft-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                error("GitHub returned HTTP $code")
            }
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
