package com.congdu.downloadall.data

import android.content.Context
import android.webkit.CookieManager
import java.io.File
import java.net.URI

data class CookiePlatform(
    val name: String,
    val loginUrl: String,
    val cookieDomains: List<String>
)

object CookieStorage {

    val platforms = listOf(
        CookiePlatform(
            name = "Facebook",
            loginUrl = "https://m.facebook.com/login/",
            cookieDomains = listOf("https://facebook.com", "https://m.facebook.com", "https://www.facebook.com")
        ),
        CookiePlatform(
            name = "Instagram",
            loginUrl = "https://www.instagram.com/accounts/login/",
            cookieDomains = listOf("https://instagram.com", "https://www.instagram.com")
        ),
        CookiePlatform(
            name = "Threads",
            loginUrl = "https://www.threads.net/login",
            cookieDomains = listOf("https://threads.net", "https://www.threads.net", "https://threads.com", "https://www.threads.com")
        ),
        CookiePlatform(
            name = "X (Twitter)",
            loginUrl = "https://x.com/i/flow/login",
            cookieDomains = listOf("https://x.com", "https://twitter.com")
        ),
        CookiePlatform(
            name = "TikTok",
            loginUrl = "https://www.tiktok.com/login",
            cookieDomains = listOf("https://tiktok.com", "https://www.tiktok.com")
        ),
        CookiePlatform(
            name = "YouTube",
            loginUrl = "https://m.youtube.com/",
            cookieDomains = listOf("https://youtube.com", "https://www.youtube.com", "https://m.youtube.com")
        )
    )

    fun getCookiesFile(context: Context): File = File(context.filesDir, "cookies.txt")

    fun hasCookies(context: Context): Boolean {
        val file = getCookiesFile(context)
        return file.exists() && file.length() > 40
    }

    fun getSavedDomains(context: Context): List<String> = runCatching {
        val file = getCookiesFile(context)
        if (!file.exists()) return emptyList()
        file.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split("\t")
                parts.firstOrNull()?.trimStart('.')
            }
            .distinct()
            .sorted()
    }.getOrDefault(emptyList())

    /**
     * Builds an HTTP `Cookie` header for [targetUrl] from saved Netscape cookies.txt
     * (used by ImageDownloader when fetching Instagram/Threads/Facebook/X pages).
     */
    fun getCookieHeaderForUrl(context: Context, targetUrl: String): String? = runCatching {
        // NEVER send private session cookies over unencrypted HTTP!
        if (!targetUrl.lowercase().startsWith("https://")) return null
        val file = getCookiesFile(context)
        if (!file.exists()) return null
        val host = URI(targetUrl).host?.lowercase() ?: return null
        val pairs = mutableListOf<String>()
        file.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .forEach { line ->
                val parts = line.split("\t")
                if (parts.size >= 7) {
                    val domain = parts[0].trimStart('.').lowercase()
                    if (host == domain || host.endsWith(".$domain")) {
                        pairs.add("${parts[5]}=${parts[6]}")
                    }
                }
            }
        pairs.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }.getOrNull()

    /**
     * Reads cookies from Android WebView CookieManager for [platform] and [currentUrl],
     * then merges them into Netscape cookies.txt format so yt-dlp can use `--cookies`.
     */
    fun saveCookiesFromWebView(
        context: Context,
        platform: CookiePlatform,
        currentUrl: String? = null
    ): Int = runCatching {
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()

        val existingMap = LinkedHashMap<String, String>()
        val file = getCookiesFile(context)
        if (file.exists()) {
            file.readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .forEach { line ->
                    val parts = line.split("\t")
                    if (parts.size >= 7) {
                        val key = "${parts[0]}|${parts[5]}"
                        existingMap[key] = line
                    }
                }
        }

        val urlsToRead = buildSet {
            addAll(platform.cookieDomains)
            if (!currentUrl.isNullOrBlank() && currentUrl.startsWith("http")) {
                add(currentUrl)
            }
        }

        var addedCount = 0
        val expiry = (System.currentTimeMillis() / 1000L) + 31_536_000L // +1 year

        for (url in urlsToRead) {
            val rawCookie = cookieManager.getCookie(url) ?: continue
            val host = runCatching { URI(url).host }.getOrNull()
                ?: url.removePrefix("https://").removePrefix("http://").substringBefore("/")
            val domain = if (host.startsWith("www.") || host.startsWith("m.")) {
                "." + host.substringAfter(".")
            } else {
                ".$host"
            }

            rawCookie.split(";").forEach { pair ->
                val trimmed = pair.trim()
                val eqIndex = trimmed.indexOf('=')
                if (eqIndex > 0) {
                    val name = trimmed.substring(0, eqIndex).trim()
                    val value = trimmed.substring(eqIndex + 1).trim()
                    if (name.isNotEmpty()) {
                        val line = "$domain\tTRUE\t/\tTRUE\t$expiry\t$name\t$value"
                        existingMap["$domain|$name"] = line
                        addedCount++
                    }
                }
            }
        }

        if (existingMap.isNotEmpty()) {
            val content = buildString {
                appendLine("# Netscape HTTP Cookie File")
                appendLine("# Generated by Download All")
                existingMap.values.forEach { appendLine(it) }
            }
            file.writeText(content)
            runCatching {
                file.setReadable(false, false)
                file.setWritable(false, false)
                file.setReadable(true, true)
                file.setWritable(true, true)
            }
        }

        addedCount
    }.getOrDefault(0)

    fun clearCookies(context: Context) {
        runCatching {
            val file = getCookiesFile(context)
            if (file.exists()) {
                val len = file.length().toInt().coerceIn(0, 64 * 1024)
                if (len > 0) file.writeBytes(ByteArray(len))
                file.delete()
            }
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }
}
