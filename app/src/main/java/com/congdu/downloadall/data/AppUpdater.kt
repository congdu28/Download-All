package com.congdu.downloadall.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.congdu.downloadall.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

sealed interface AppUpdateResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateResult
    data class UpToDate(val currentVersion: String) : AppUpdateResult
    data class Error(val message: String) : AppUpdateResult
}

enum class ApkInstallOutcome {
    INSTALLER_OPENED,
    NEED_INSTALL_PERMISSION
}

object AppUpdater {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/congdu28/Download-All/releases/latest"

    suspend fun checkForUpdate(): AppUpdateResult = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "DownloadAll-Android/${BuildConfig.VERSION_NAME}")
            }

            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                return@withContext AppUpdateResult.Error("Không thể kiểm tra cập nhật (HTTP ${conn.responseCode})")
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val remoteVersion = tagName.removePrefix("v").removePrefix("V")
            val htmlUrl = json.optString("html_url", "https://github.com/congdu28/Download-All/releases")
            val releaseNotes = json.optString("body", "").trim()

            if (!isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME)) {
                return@withContext AppUpdateResult.UpToDate(BuildConfig.VERSION_NAME)
            }

            val assets = json.optJSONArray("assets")
            val preferredAbi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
                ?: "arm64-v8a"

            var matchedAsset: JSONObject? = null
            var fallbackAsset: JSONObject? = null

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    if (name.contains(preferredAbi, ignoreCase = true)) {
                        matchedAsset = asset
                        break
                    }
                    if (name.contains("universal", ignoreCase = true) || fallbackAsset == null) {
                        fallbackAsset = asset
                    }
                }
            }

            val chosen = matchedAsset ?: fallbackAsset
                ?: return@withContext AppUpdateResult.Error("Bản $tagName chưa có tệp APK để tải")

            AppUpdateResult.UpdateAvailable(
                AppReleaseInfo(
                    tagName = tagName,
                    versionName = remoteVersion,
                    releaseNotes = releaseNotes,
                    apkName = chosen.optString("name", "DownloadAll-$tagName.apk"),
                    apkDownloadUrl = chosen.optString("browser_download_url", ""),
                    apkSizeBytes = chosen.optLong("size", 0L),
                    htmlUrl = htmlUrl
                )
            )
        } catch (e: Exception) {
            AppUpdateResult.Error(e.message ?: "Lỗi kết nối mạng khi kiểm tra cập nhật")
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (Float) -> Unit
    ): Result<ApkInstallOutcome> = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                withContext(Dispatchers.Main) {
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(permIntent)
                }
                return@withContext Result.success(ApkInstallOutcome.NEED_INSTALL_PERMISSION)
            }

            val updatesDir = (context.getExternalFilesDir("updates") ?: File(context.cacheDir, "updates"))
                .apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val apkFile = File(updatesDir, release.apkName)

            val conn = openWithRedirects(release.apkDownloadUrl)
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                return@withContext Result.failure(IllegalStateException("Tải APK thất bại (HTTP $code)"))
            }

            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            conn.inputStream.use { input ->
                apkFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            conn.disconnect()

            withContext(Dispatchers.Main) {
                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
            }
            Result.success(ApkInstallOutcome.INSTALLER_OPENED)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun openWithRedirects(startUrl: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "DownloadAll-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect thiếu Location header")
                }
                currentUrl = location
            } else {
                return conn
            }
        }
        throw IllegalStateException("Quá nhiều lần chuyển hướng khi tải APK")
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val remoteParts = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val localParts = local.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }
}
