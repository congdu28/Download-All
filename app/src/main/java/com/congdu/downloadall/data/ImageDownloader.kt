package com.congdu.downloadall.data

import android.content.Context
import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

object ImageDownloader {

    private const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val DIRECT_IMG_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif")

    fun downloadImagesToStaging(
        context: Context,
        rawUrl: String,
        stagingDir: File,
        useCookies: Boolean,
        isCancelled: AtomicBoolean,
        preselectedUrls: List<String> = emptyList(),
        onProgress: (Float, String) -> Unit
    ): Int {
        onProgress(-1f, "Đang phân tích liên kết ảnh...")

        val imageUrls = if (preselectedUrls.isNotEmpty()) {
            preselectedUrls.distinct()
        } else {
            val directCheck = probeDirectImage(context, rawUrl, useCookies)
            if (directCheck != null) {
                listOf(directCheck)
            } else {
                extractImageUrls(context, rawUrl, useCookies, onProgress)
            }
        }

        if (isCancelled.get()) return 0

        if (imageUrls.isEmpty()) {
            throw IllegalStateException(
                "Không tìm thấy ảnh nào từ liên kết này. Nếu là bài viết Instagram/Threads/Facebook, hãy đăng nhập lưu Cookie trong mục Cài đặt."
            )
        }

        var savedCount = 0
        val timestamp = System.currentTimeMillis()
        val total = imageUrls.size

        imageUrls.forEachIndexed { index, imgUrl ->
            if (isCancelled.get()) return savedCount
            val pct = ((index.toFloat() / total.toFloat()) * 100f).coerceIn(0f, 99f)
            onProgress(pct, "Đang tải ảnh ${index + 1}/$total...")

            val downloaded = runCatching {
                downloadSingleImage(
                    context = context,
                    imageUrl = imgUrl,
                    stagingDir = stagingDir,
                    baseName = "Image_${timestamp}_${index + 1}",
                    useCookies = useCookies
                )
            }.getOrDefault(false)

            if (downloaded) savedCount++
        }

        onProgress(100f, "Đã tải xong $savedCount/$total ảnh")
        return savedCount
    }

    fun extractGalleryUrlsFast(context: Context, rawUrl: String, useCookies: Boolean = true): List<String> {
        val direct = probeDirectImage(context, rawUrl, useCookies)
        if (direct != null) return listOf(direct)

        val lower = rawUrl.lowercase()
        if (lower.contains("tiktok.com")) {
            val tiktokImages = extractFromTikTok(rawUrl)
            if (tiktokImages.isNotEmpty()) return tiktokImages
        }
        if (lower.contains("x.com/") || lower.contains("twitter.com/")) {
            val twImages = extractFromTwitter(rawUrl)
            if (twImages.isNotEmpty()) return twImages
        }
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            val vid = extractYouTubeId(rawUrl)
            if (!vid.isNullOrBlank()) {
                val maxRes = "https://i.ytimg.com/vi/$vid/maxresdefault.jpg"
                return listOf(if (probeDirectImage(context, maxRes, false) != null) maxRes else "https://i.ytimg.com/vi/$vid/hqdefault.jpg")
            }
        }
        return extractFromHtml(context, rawUrl, useCookies)
    }

    private fun probeDirectImage(context: Context, url: String, useCookies: Boolean): String? {
        val pathExt = Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (pathExt in DIRECT_IMG_EXTS) return url

        return runCatching {
            val conn = openConnection(context, url, useCookies, method = "HEAD")
            val contentType = conn.contentType?.lowercase().orEmpty()
            val finalUrl = conn.url.toString()
            conn.disconnect()
            if (contentType.startsWith("image/")) finalUrl else null
        }.getOrNull()
    }

    private fun extractImageUrls(
        context: Context,
        url: String,
        useCookies: Boolean,
        onProgress: (Float, String) -> Unit
    ): List<String> {
        val lower = url.lowercase()
        val found = LinkedHashSet<String>()

        // A. X / Twitter -> vxtwitter & fxtwitter JSON APIs (supports multi-photo tweets!)
        if (lower.contains("x.com/") || lower.contains("twitter.com/")) {
            onProgress(-1f, "Đang lấy ảnh chất lượng gốc từ X...")
            found.addAll(extractFromTwitter(url))
            if (found.isNotEmpty()) return found.toList()
        }

        // B. TikTok Photo Slideshows -> tikwm API
        if (lower.contains("tiktok.com")) {
            onProgress(-1f, "Đang lấy bộ ảnh từ TikTok...")
            found.addAll(extractFromTikTok(url))
            if (found.isNotEmpty()) return found.toList()
        }

        // C. YouTube Thumbnail
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            val videoId = extractYouTubeId(url)
            if (!videoId.isNullOrBlank()) {
                val maxRes = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
                if (probeDirectImage(context, maxRes, false) != null) {
                    return listOf(maxRes)
                }
                return listOf("https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
            }
        }

        // D. HTML & embedded JSON extraction (Instagram, Threads, Facebook, Pinterest, Web)
        onProgress(-1f, "Đang quét ảnh từ trang web...")
        found.addAll(extractFromHtml(context, url, useCookies))
        if (found.isNotEmpty()) return found.toList()

        // E. yt-dlp metadata fallback (Reddit, Imgur, etc.)
        onProgress(-1f, "Đang kiểm tra ảnh qua yt-dlp...")
        found.addAll(extractFromYtDlpJson(context, url, useCookies))

        return found.toList()
    }

    private fun extractFromTwitter(url: String): List<String> {
        val statusRegex = Regex("""(?:x\.com|twitter\.com)/([^/\s]+)/status/(\d+)""", RegexOption.IGNORE_CASE)
        val match = statusRegex.find(url) ?: return emptyList()
        val user = match.groupValues[1]
        val statusId = match.groupValues[2]

        // 1. Primary: api.fxtwitter.com (reliable 200 OK)
        runCatching {
            val text = httpGetText("https://api.fxtwitter.com/$user/status/$statusId")
            val json = JSONObject(text)
            val photos = json.optJSONObject("tweet")?.optJSONObject("media")?.optJSONArray("photos")
            val result = mutableListOf<String>()
            if (photos != null) {
                for (i in 0 until photos.length()) {
                    val u = photos.getJSONObject(i).optString("url")
                    if (u.startsWith("http")) result.add(u)
                }
            }
            if (result.isNotEmpty()) return result
        }

        // 2. Fallback: api.vxtwitter.com
        runCatching {
            val text = httpGetText("https://api.vxtwitter.com/$user/status/$statusId")
            val json = JSONObject(text)
            val result = mutableListOf<String>()
            val mediaExtended = json.optJSONArray("media_extended")
            if (mediaExtended != null) {
                for (i in 0 until mediaExtended.length()) {
                    val item = mediaExtended.getJSONObject(i)
                    if (item.optString("type") == "image") {
                        val img = item.optString("url")
                        if (img.startsWith("http")) result.add(img)
                    }
                }
            }
            if (result.isEmpty()) {
                val urls = json.optJSONArray("mediaURLs")
                if (urls != null) {
                    for (i in 0 until urls.length()) {
                        val u = urls.optString(i)
                        if (u.startsWith("http") && !u.contains(".mp4")) result.add(u)
                    }
                }
            }
            if (result.isNotEmpty()) return result
        }

        return emptyList()
    }

    private fun extractFromTikTok(url: String): List<String> = runCatching {
        val encoded = URLEncoder.encode(url, "UTF-8")
        val text = httpGetText("https://www.tikwm.com/api/?url=$encoded")
        val data = JSONObject(text).optJSONObject("data") ?: return emptyList()
        val images = data.optJSONArray("images")
        val result = mutableListOf<String>()
        if (images != null) {
            for (i in 0 until images.length()) {
                val u = images.optString(i)
                if (u.startsWith("http")) result.add(u)
            }
        }
        if (result.isEmpty()) {
            val cover = data.optString("origin_cover").ifBlank { data.optString("cover") }
            if (cover.startsWith("http")) result.add(cover)
        }
        result
    }.getOrDefault(emptyList())

    private fun extractYouTubeId(url: String): String? {
        val patterns = listOf(
            Regex("""(?:v=|/shorts/|youtu\.be/|/embed/)([a-zA-Z0-9_-]{11})""")
        )
        return patterns.firstNotNullOfOrNull { it.find(url)?.groupValues?.getOrNull(1) }
    }

    private fun extractFromHtml(context: Context, url: String, useCookies: Boolean): List<String> = runCatching {
        val conn = openConnection(context, url, useCookies, method = "GET")
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return emptyList()
        }
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val result = LinkedHashSet<String>()

        // 1. Instagram / Threads carousel high-res display_url
        val displayUrlRegex = Regex(""""display_url"\s*:\s*"(https?:[^"]+)"""")
        displayUrlRegex.findAll(html).forEach { m ->
            val cleaned = cleanEscapedUrl(m.groupValues[1])
            if (isLikelyContentImage(cleaned)) result.add(cleaned)
        }

        // 2. Instagram / Threads image_versions2 candidates
        val candidatesRegex = Regex(""""image_versions2"\s*:\s*\{\s*"candidates"\s*:\s*\[\s*\{[^}]*"url"\s*:\s*"(https?:[^"]+)"""")
        candidatesRegex.findAll(html).forEach { m ->
            val cleaned = cleanEscapedUrl(m.groupValues[1])
            if (isLikelyContentImage(cleaned)) result.add(cleaned)
        }

        // 3. OpenGraph og:image & twitter:image meta tags
        val metaPatterns = listOf(
            Regex("""<meta[^>]+property=["']og:image(?::secure_url)?["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["'](https?://[^"']+)["'][^>]+property=["']og:image(?::secure_url)?["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name=["']twitter:image(?::src)?["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["'](https?://[^"']+)["'][^>]+name=["']twitter:image(?::src)?["']""", RegexOption.IGNORE_CASE)
        )
        metaPatterns.forEach { regex ->
            regex.findAll(html).forEach { m ->
                val cleaned = cleanEscapedUrl(m.groupValues[1])
                if (isLikelyContentImage(cleaned)) result.add(cleaned)
            }
        }

        result.take(20)
    }.getOrDefault(emptyList())

    private fun extractFromYtDlpJson(context: Context, url: String, useCookies: Boolean): List<String> = runCatching {
        val request = YoutubeDLRequest(url)
        request.addOption("--dump-single-json")
        request.addOption("--skip-download")
        request.addOption("--no-warnings")
        if (useCookies && CookieStorage.hasCookies(context)) {
            request.addOption("--cookies", CookieStorage.getCookiesFile(context).absolutePath)
        }
        val response = YoutubeDL.getInstance().execute(request)
        val out = response.out.trim()
        if (out.isBlank()) return emptyList()

        val json = JSONObject(out)
        val result = LinkedHashSet<String>()

        val entries = json.optJSONArray("entries")
        if (entries != null) {
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val thumb = entry.optString("thumbnail")
                val entryUrl = entry.optString("url")
                if (entryUrl.startsWith("http") && isImageUrlPath(entryUrl)) {
                    result.add(entryUrl)
                } else if (thumb.startsWith("http")) {
                    result.add(thumb)
                }
            }
        }

        if (result.isEmpty()) {
            val thumb = json.optString("thumbnail")
            if (thumb.startsWith("http")) result.add(thumb)
        }

        result.take(20)
    }.getOrDefault(emptyList())

    private fun downloadSingleImage(
        context: Context,
        imageUrl: String,
        stagingDir: File,
        baseName: String,
        useCookies: Boolean
    ): Boolean {
        val conn = openConnection(context, imageUrl, useCookies, method = "GET")
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return false
        }

        val contentType = conn.contentType?.lowercase().orEmpty()
        val ext = when {
            contentType.contains("png") -> "png"
            contentType.contains("webp") -> "webp"
            contentType.contains("gif") -> "gif"
            contentType.contains("jpeg") || contentType.contains("jpg") -> "jpg"
            else -> {
                val fromUrl = Uri.parse(imageUrl).lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
                if (fromUrl in DIRECT_IMG_EXTS) fromUrl else "jpg"
            }
        }

        val outFile = File(stagingDir, "$baseName.$ext")
        conn.inputStream.use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        conn.disconnect()
        return outFile.exists() && outFile.length() > 1024
    }

    private fun httpGetText(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", CHROME_UA)
            setRequestProperty("Accept", "application/json, text/html, */*")
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        return text
    }

    private fun openConnection(
        context: Context,
        startUrl: String,
        useCookies: Boolean,
        method: String
    ): HttpURLConnection {
        var currentUrl = startUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", CHROME_UA)
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (useCookies) {
                    CookieStorage.getCookieHeaderForUrl(context, currentUrl)?.let { cookieHeader ->
                        setRequestProperty("Cookie", cookieHeader)
                    }
                }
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

    private fun cleanEscapedUrl(raw: String): String {
        return raw
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .trim()
    }

    private fun isImageUrlPath(url: String): Boolean {
        val ext = Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in DIRECT_IMG_EXTS
    }

    private fun isLikelyContentImage(url: String): Boolean {
        if (!url.startsWith("http")) return false
        val lower = url.lowercase()
        val skipKeywords = listOf("favicon", "sprite", "rsrc.php", "static.xx.fbcdn.net/rsrc", "logo", "icon_16", "icon_32")
        return skipKeywords.none { lower.contains(it) }
    }
}
