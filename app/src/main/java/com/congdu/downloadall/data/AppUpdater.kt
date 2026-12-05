package com.congdu.downloadall.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.congdu.downloadall.BuildConfig
import com.congdu.downloadall.security.AppSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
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

    suspend fun checkForUpdate(): AppUpdateResult = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(AppSecurity.latestReleaseUrl()).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) DownloadAll/${BuildConfig.VERSION_NAME}")
            }

            val responseCode = conn.responseCode
            val location = conn.getHeaderField("Location")
            conn.disconnect()

            if (responseCode !in 300..399 || location.isNullOrBlank()) {
                return@withContext AppUpdateResult.Error("Không thể kiểm tra cập nhật (HTTP $responseCode)")
            }

            val tagName = location.substringAfterLast("/tag/").substringBefore("?").trim()
            if (tagName.isBlank() || tagName.contains("/") || tagName.contains("..")) {
                return@withContext AppUpdateResult.Error("Chưa có phiên bản phát hành mới")
            }

            val remoteVersion = tagName.removePrefix("v").removePrefix("V")
            if (!isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME)) {
                return@withContext AppUpdateResult.UpToDate(BuildConfig.VERSION_NAME)
            }

            val preferredAbi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
                ?: "arm64-v8a"

            val assetInfo = findApkFromExpandedAssets(tagName, preferredAbi)
                ?: Pair(
                    "DownloadAll-$tagName-$preferredAbi.apk",
                    "${AppSecurity.releaseHost()}${AppSecurity.downloadSegment()}$tagName/DownloadAll-$tagName-$preferredAbi.apk"
                )

            val apkSize = probeFileSize(assetInfo.second)

            AppUpdateResult.UpdateAvailable(
                AppReleaseInfo(
                    tagName = tagName,
                    versionName = remoteVersion,
                    apkName = assetInfo.first,
                    apkDownloadUrl = assetInfo.second,
                    apkSizeBytes = apkSize
                )
            )
        } catch (e: Exception) {
            AppUpdateResult.Error("Không thể kết nối máy chủ cập nhật. Vui lòng thử lại sau.")
        }
    }

    private fun findApkFromExpandedAssets(tagName: String, preferredAbi: String): Pair<String, String>? = runCatching {
        val url = AppSecurity.expandedAssetsUrl(tagName)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) DownloadAll/${BuildConfig.VERSION_NAME}")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return null
        }
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val dlPrefix = Regex.escape(AppSecurity.downloadSegment())
        val regex = Regex("""$dlPrefix[^"'\s]+\.apk""")
        val paths = regex.findAll(html).map { it.value }.distinct().toList()
        if (paths.isEmpty()) return null

        val matchedPath = paths.firstOrNull { it.contains(preferredAbi, ignoreCase = true) }
            ?: paths.firstOrNull { it.contains("universal", ignoreCase = true) }
            ?: paths.first()

        val name = matchedPath.substringAfterLast("/").replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        Pair(name, "${AppSecurity.releaseHost()}$matchedPath")
    }.getOrNull()

    private fun probeFileSize(url: String): Long = runCatching {
        val conn = openHttpsWithRedirects(url, method = "HEAD")
        val len = conn.contentLengthLong
        conn.disconnect()
        if (len > 0L) len else 0L
    }.getOrDefault(0L)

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

            // Prevent path traversal via sanitized filename
            val safeFileName = File(release.apkName).name.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            val apkFile = File(updatesDir, safeFileName)

            val conn = openHttpsWithRedirects(release.apkDownloadUrl, method = "GET")
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                return@withContext Result.failure(IllegalStateException("Tải bản cập nhật thất bại (HTTP $code)"))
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

            // Verify cryptographic signing certificate before installing!
            if (!AppSecurity.verifyDownloadedApkSignature(context, apkFile)) {
                apkFile.delete()
                return@withContext Result.failure(
                    SecurityException("Chữ ký số tệp cập nhật không hợp lệ — đã hủy cài đặt để bảo vệ thiết bị.")
                )
            }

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

    private fun openHttpsWithRedirects(startUrl: String, method: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxRedirects) {
            if (!currentUrl.lowercase().startsWith("https://")) {
                throw SecurityException("Chỉ cho phép kết nối HTTPS bảo mật khi tải bản cập nhật")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) DownloadAll/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Chuyển hướng không hợp lệ")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Quá nhiều lần chuyển hướng khi tải bản cập nhật")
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
