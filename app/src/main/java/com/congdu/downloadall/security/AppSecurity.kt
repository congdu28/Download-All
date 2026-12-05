package com.congdu.downloadall.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.congdu.downloadall.BuildConfig
import java.io.File
import java.net.URI
import java.security.MessageDigest

/**
 * Runtime integrity, anti-tamper, signing-certificate verification, and obfuscated endpoint vault.
 * Keeps repository metadata out of plaintext DEX/resources and blocks repackaged/debuggable clones.
 */
object AppSecurity {

    private val KEY = byteArrayOf(
        0x5A.toByte(), 0x3C.toByte(), 0x71.toByte(), 0x9E.toByte(),
        0x24.toByte(), 0xD3.toByte(), 0x6B.toByte(), 0x19.toByte()
    )

    // XOR-obfuscated release channel coordinates (zero plaintext strings in DEX!)
    private val ENC_HOST = byteArrayOf(
        53, 92, 36, -64, 108, -95, 17, 84, 82, 41, -116, 96, -14, 1, -8, -80, -30, -75
    )
    private val ENC_REPO = byteArrayOf(
        114, 75, 63, -34, 120, -1, 75, 73, 13, 111, -68, 103, -16, 13, -70, -68, -20, -68, -83, 33, 67, -89
    )
    private val ENC_LATEST = byteArrayOf(
        114, 90, 53, -36, 122, -6, 77, 30, 70, 111, -108, 105, -13, 6, -91, -89
    )
    private val ENC_ASSETS = byteArrayOf(
        114, 90, 53, -36, 122, -6, 77, 30, 70, 111, -99, 112, -9, 2, -72, -73, -24, -68, -33, 1, 92, -72, 43, 95, 22, 95
    )
    private val ENC_DL = byteArrayOf(
        114, 90, 53, -36, 122, -6, 77, 30, 70, 111, -100, 103, -16, 13, -70, -68, -20, -68, -81
    )
    private val ENC_CERT_SHA256 = byteArrayOf(
        105, 73, 103, -123, 43, -82, 10, 66, 6, 120, -99, 58, -74, 80, -76, -74,
        -66, -23, -74, 83, 31, -6, 124, 31, 7, 71, 76, -100, 52, 97, -123, -78,
        -97, -23, -44, 52, -102, 94, -86, 41, 55, 22, 61, -102, 83, -25, 82, 22,
        21, -120, -127, 48, -70, 88, -52, -81, -73, -29, -69, -7, 7, -64, 118, 70
    )

    private fun decode(data: ByteArray): String {
        val out = ByteArray(data.size)
        for (i in data.indices) {
            val k = KEY[i % KEY.size].toInt() and 0xFF
            val salt = (i * 13 + 7) and 0xFF
            out[i] = ((data[i].toInt() and 0xFF) xor k xor salt).toByte()
        }
        return String(out, Charsets.UTF_8)
    }

    internal fun releaseHost(): String = decode(ENC_HOST)
    internal fun releaseRepoPath(): String = decode(ENC_REPO)
    internal fun releaseBaseUrl(): String = releaseHost() + releaseRepoPath()
    internal fun latestReleaseUrl(): String = releaseBaseUrl() + decode(ENC_LATEST)
    internal fun expandedAssetsUrl(tag: String): String = releaseBaseUrl() + decode(ENC_ASSETS) + tag
    internal fun downloadSegment(): String = releaseRepoPath() + decode(ENC_DL)
    private fun expectedCertSha256(): String = decode(ENC_CERT_SHA256)

    /**
     * Verifies runtime app integrity in release builds:
     * 1. Rejects repackaged APKs with android:debuggable="true" or attached debugger.
     * 2. Verifies the installed APK's signing certificate matches our official release keystore SHA-256.
     */
    fun verifyRuntimeIntegrity(context: Context): Boolean {
        if (BuildConfig.DEBUG) return true

        val isDebuggableFlag = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggableFlag || Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
            return false
        }

        val currentHashes = getInstalledSigningSha256(context)
        val expected = expectedCertSha256()
        return currentHashes.any { it.equals(expected, ignoreCase = true) }
    }

    /**
     * Verifies that a downloaded update APK matches BOTH our package ID and official signing certificate
     * before handing it to the Android package installer (prevents MITM / spoofed APK replacement).
     */
    fun verifyDownloadedApkSignature(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile || apkFile.length() < 1024L) return false
        return runCatching {
            val pm = context.packageManager
            val pkgInfo: PackageInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }

            if (pkgInfo == null || pkgInfo.packageName != context.packageName) {
                return false
            }

            val apkHashes = extractSigningHashes(pkgInfo)
            val expected = expectedCertSha256()
            apkHashes.any { it.equals(expected, ignoreCase = true) }
        }.getOrDefault(false)
    }

    /**
     * Strict URL sanitizer blocking file://, content://, javascript:, control chars,
     * and yt-dlp CLI flag injection (strings starting with '-').
     */
    fun isSafeWebUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 4096) return false
        if (trimmed.startsWith("-")) return false
        if (trimmed.any { it.isISOControl() }) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    private fun getInstalledSigningSha256(context: Context): List<String> = runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        extractSigningHashes(pkgInfo)
    }.getOrDefault(emptyList())

    private fun extractSigningHashes(pkgInfo: PackageInfo): List<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = pkgInfo.signingInfo ?: return emptyList()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        } ?: return emptyList()

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            val digest = md.digest(sig.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        }
    }
}
