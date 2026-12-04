package com.congdu.downloadall.data

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

data class TikTokMeta(
    val id: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val hdPlayUrl: String?,
    val playUrl: String?,
    val musicUrl: String?,
    val imageUrls: List<String>
)

/**
 * Direct anti-IP-block TikTok extractor & downloader (HD no-watermark MP4, MP3 audio, and photo slideshows).
 * Avoids TikTok's aggressive yt-dlp IP blocking on Vietnamese ISP connections.
 */
object TikTokDownloader {

    private const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun isTikTokUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("tiktok.com")
    }

    fun fetchMeta(rawUrl: String): TikTokMeta? = runCatching {
        val encoded = URLEncoder.encode(rawUrl.trim(), "UTF-8")
        val apiUrl = "https://www.tikwm.com/api/?url=$encoded&hd=1"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", CHROME_UA)
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return null
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val root = JSONObject(body)
        if (root.optInt("code", -1) != 0) return null
        val data = root.optJSONObject("data") ?: return null

        val id = data.optString("id").ifBlank { System.currentTimeMillis().toString() }
        val title = data.optString("title").trim().ifBlank { "TikTok_$id" }
        val authorObj = data.optJSONObject("author")
        val author = authorObj?.optString("nickname")?.takeIf { it.isNotBlank() }
            ?: authorObj?.optString("unique_id")?.takeIf { it.isNotBlank() }?.let { "@$it" }

        val cover = normalizeTikwmUrl(data.optString("origin_cover").ifBlank { data.optString("cover") })
        val hdPlay = normalizeTikwmUrl(data.optString("hdplay"))
        val play = normalizeTikwmUrl(data.optString("play"))
        val music = normalizeTikwmUrl(data.optString("music"))

        val images = mutableListOf<String>()
        val imgArr = data.optJSONArray("images")
        if (imgArr != null) {
            for (i in 0 until imgArr.length()) {
                normalizeTikwmUrl(imgArr.optString(i))?.let { images.add(it) }
            }
        }

        TikTokMeta(
            id = id,
            title = title,
            author = author,
            coverUrl = cover,
            hdPlayUrl = hdPlay,
            playUrl = play,
            musicUrl = music,
            imageUrls = images
        )
    }.getOrNull()

    fun downloadToStaging(
        rawUrl: String,
        mediaType: MediaType,
        stagingDir: File,
        isCancelled: AtomicBoolean,
        onProgress: (Float, String) -> Unit
    ): Boolean {
        onProgress(-1f, "Đang lấy link TikTok HD không logo...")
        val meta = fetchMeta(rawUrl) ?: return false
        if (isCancelled.get()) return false

        val safeTitle = sanitizeFilename(meta.title).take(80).ifBlank { "TikTok" }

        val (targetUrl, fileExt, label) = when (mediaType) {
            MediaType.AUDIO -> {
                val url = meta.musicUrl ?: return false
                Triple(url, "mp3", "nhạc TikTok")
            }

            MediaType.VIDEO -> {
                val url = meta.hdPlayUrl ?: meta.playUrl ?: return false
                Triple(url, "mp4", "video TikTok HD")
            }

            MediaType.IMAGE -> return false
        }

        val outFile = File(stagingDir, "$safeTitle [${meta.id}].$fileExt")
        onProgress(0f, "Đang tải $label...")

        val conn = openWithRedirects(targetUrl)
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return false
        }

        val totalBytes = conn.contentLengthLong
        var downloaded = 0L
        var lastReport = 0L

        conn.inputStream.use { input ->
            outFile.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    if (isCancelled.get()) {
                        conn.disconnect()
                        runCatching { outFile.delete() }
                        return false
                    }
                    output.write(buffer, 0, read)
                    downloaded += read
                    val now = System.currentTimeMillis()
                    if (totalBytes > 0L && now - lastReport >= 250L) {
                        lastReport = now
                        val pct = ((downloaded.toFloat() / totalBytes.toFloat()) * 100f).coerceIn(0f, 99f)
                        onProgress(pct, "Đang tải $label (${pct.toInt()}%)...")
                    }
                }
            }
        }
        conn.disconnect()

        if (!outFile.exists() || outFile.length() < 1024) {
            runCatching { outFile.delete() }
            return false
        }

        onProgress(100f, "Hoàn tất tải $label")
        return true
    }

    private fun openWithRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", CHROME_UA)
                setRequestProperty("Referer", "https://www.tikwm.com/")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Missing redirect location")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Quá nhiều lần chuyển hướng")
    }

    private fun normalizeTikwmUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("/") -> "https://www.tikwm.com$trimmed"
            else -> null
        }
    }

    private fun sanitizeFilename(name: String): String {
        return name
            .replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
