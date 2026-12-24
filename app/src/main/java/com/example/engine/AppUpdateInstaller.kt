package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : ApkDownloadState {
        val progress: Float?
            get() = if (totalBytes > 0L) {
                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
    }
    data class ReadyToInstall(val apkFile: File) : ApkDownloadState
    data class NeedsInstallPermission(val apkFile: File) : ApkDownloadState
    data class Error(val message: String) : ApkDownloadState
}

object AppUpdateInstaller {
    private const val UPDATES_SUBDIR = "updates"
    private const val APK_FILENAME = "delocraft-update.apk"
    private const val PART_FILENAME = "delocraft-update.apk.part"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val PROGRESS_EMIT_INTERVAL_MS = 120L
    internal const val MIN_VALID_APK_BYTES = 100_000L

    private val ALLOWED_REDIRECT_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val ZIP_LOCAL_FILE_HEADER = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun updatesDir(context: Context): File =
        File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }

    fun clearCachedUpdates(context: Context) {
        val dir = File(context.cacheDir, UPDATES_SUBDIR)
        if (dir.exists()) {
            dir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
    }

    internal fun isAllowedRedirectUrl(rawUrl: String): Boolean {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        return host in ALLOWED_REDIRECT_HOSTS
    }

    internal fun isValidApkFile(file: File, minBytes: Long = MIN_VALID_APK_BYTES): Boolean {
        if (!file.exists() || !file.isFile || file.length() < minBytes) return false
        val header = ByteArray(4)
        val read = runCatching {
            FileInputStream(file).use { input -> input.read(header) }
        }.getOrDefault(-1)
        if (read < 4) return false
        return header.contentEquals(ZIP_LOCAL_FILE_HEADER)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes.toDouble() / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openUnknownAppSourcesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!isValidApkFile(apkFile)) return false
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!AppUpdateChecker.isAllowedGitHubUrl(apkUrl)) {
            return@withContext Result.failure(
                SecurityException("Blocked untrusted update download URL.")
            )
        }

        clearCachedUpdates(context)
        val dir = updatesDir(context)
        val partFile = File(dir, PART_FILENAME)
        val finalFile = File(dir, APK_FILENAME)
        var connection: HttpURLConnection? = null

        try {
            connection = openValidatedConnection(apkUrl)
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("GitHub returned HTTP $responseCode while downloading the update.")
                )
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: -1L
            var downloadedBytes = 0L
            var lastEmitMs = 0L
            val buffer = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloadedBytes += count

                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                            lastEmitMs = now
                            onProgress(downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            onProgress(downloadedBytes, if (totalBytes > 0L) totalBytes else downloadedBytes)

            if (!isValidApkFile(partFile)) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Downloaded file is not a valid Android APK.")
                )
            }

            if (finalFile.exists()) {
                runCatching { finalFile.delete() }
            }
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                runCatching { partFile.delete() }
            }
            Result.success(finalFile)
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            Result.failure(
                IllegalStateException(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "Couldn't download update. Check your connection and try again."
                )
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun openValidatedConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/octet-stream, */*")
                setRequestProperty("User-Agent", "DeloCraft-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = conn.responseCode
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308

            if (!isRedirect) {
                return conn
            }

            val location = conn.getHeaderField("Location").orEmpty()
            conn.disconnect()
            if (location.isBlank()) {
                throw IllegalStateException("Update redirect missing target location.")
            }
            val resolved = URL(URL(currentUrl), location).toString()
            if (!isAllowedRedirectUrl(resolved)) {
                throw SecurityException("Blocked redirect to untrusted host.")
            }
            currentUrl = resolved
        }
        throw IllegalStateException("Too many redirects while downloading update.")
    }
}
