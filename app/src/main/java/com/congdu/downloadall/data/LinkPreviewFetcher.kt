package com.congdu.downloadall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

data class LinkPreviewInfo(
    val url: String,
    val sourceName: String,
    val title: String?,
    val author: String?,
    val thumbnail: Bitmap?,
    val galleryImageUrls: List<String> = emptyList(),
    val suggestedMediaType: MediaType = MediaType.VIDEO
)

object LinkPreviewFetcher {

    private const val CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val AUDIO_DOMAINS = listOf(
        "music.youtube.com",
        "soundcloud.com",
        "zingmp3.vn",
        "nhaccuatui.com",
        "audiomack.com",
        "bandcamp.com"
    )

    private val DIRECT_AUDIO_EXTS = listOf(".mp3", ".m4a", ".flac", ".wav", ".ogg", ".opus", ".aac")
    private val DIRECT_IMAGE_EXTS = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif", ".bmp")

    suspend fun fetchPreview(context: Context, rawUrl: String): LinkPreviewInfo? = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return@withContext null

        val sourceName = detectSourceLabel(url)
        val lower = url.lowercase()
        val pathLower = lower.substringBefore("?")

        var title: String? = null
        var author: String? = null
        var thumbUrl: String? = null
        val galleryUrls = LinkedHashSet<String>()
        var suggestedType: MediaType = when {
            DIRECT_IMAGE_EXTS.any { pathLower.endsWith(it) } -> MediaType.IMAGE
            DIRECT_AUDIO_EXTS.any { pathLower.endsWith(it) } -> MediaType.AUDIO
            AUDIO_DOMAINS.any { lower.contains(it) } -> MediaType.AUDIO
            lower.contains("pinterest.com/pin") || lower.contains("pin.it") -> MediaType.IMAGE
            else -> MediaType.VIDEO
        }

        // 1. Direct image URL
        if (DIRECT_IMAGE_EXTS.any { pathLower.endsWith(it) }) {
            val bmp = downloadBitmap(context, url, maxWidth = 720)
            return@withContext LinkPreviewInfo(
                url = url,
                sourceName = sourceName,
                title = url.substringAfterLast("/").substringBefore("?").ifBlank { "Hình ảnh trực tiếp" },
                author = null,
                thumbnail = bmp,
                galleryImageUrls = listOf(url),
                suggestedMediaType = MediaType.IMAGE
            )
        }

        // 2. YouTube / YouTube Music oEmbed + thumbnail
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            if (lower.contains("music.youtube.com")) {
                suggestedType = MediaType.AUDIO
            }
            runCatching {
                val encoded = URLEncoder.encode(url, "UTF-8")
                val json = JSONObject(httpGetText(context, "https://www.youtube.com/oembed?url=$encoded&format=json", false))
                title = json.optString("title").takeIf { it.isNotBlank() }
                author = json.optString("author_name").takeIf { it.isNotBlank() }
                thumbUrl = json.optString("thumbnail_url").takeIf { it.startsWith("http") }
            }
            val vid = Regex("""(?:v=|/shorts/|youtu\.be/|/embed/)([a-zA-Z0-9_-]{11})""").find(url)?.groupValues?.getOrNull(1)
            if (!vid.isNullOrBlank()) {
                val hq = "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                if (thumbUrl == null) thumbUrl = hq
                galleryUrls.add("https://i.ytimg.com/vi/$vid/maxresdefault.jpg")
            } else if (thumbUrl != null) {
                galleryUrls.add(thumbUrl!!)
            }
        }

        // 3. TikTok (detects Photo Slideshow vs Video accurately!)
        if (lower.contains("tiktok.com")) {
            TikTokDownloader.fetchMeta(url)?.let { meta ->
                title = meta.title.takeIf { it.isNotBlank() }
                author = meta.author
                thumbUrl = meta.coverUrl ?: meta.imageUrls.firstOrNull()
                if (meta.imageUrls.isNotEmpty()) {
                    // TikTok Photo Mode / Slideshow -> automatically recommend IMAGE tab!
                    suggestedType = MediaType.IMAGE
                    galleryUrls.addAll(meta.imageUrls)
                } else {
                    suggestedType = MediaType.VIDEO
                    if (!meta.coverUrl.isNullOrBlank()) {
                        galleryUrls.add(meta.coverUrl)
                    }
                }
            }
            if (lower.contains("/photo/")) {
                suggestedType = MediaType.IMAGE
            }
            if (thumbUrl == null) {
                runCatching {
                    val encoded = URLEncoder.encode(url, "UTF-8")
                    val json = JSONObject(httpGetText(context, "https://www.tiktok.com/oembed?url=$encoded", false))
                    title = title ?: json.optString("title").takeIf { it.isNotBlank() }
                    author = author ?: json.optString("author_name").takeIf { it.isNotBlank() }
                    thumbUrl = json.optString("thumbnail_url").takeIf { it.startsWith("http") }
                    thumbUrl?.let { galleryUrls.add(it) }
                }
            }
        }

        // 4. X / Twitter via vxtwitter (detects Photo tweet vs Video tweet!)
        if (lower.contains("x.com/") || lower.contains("twitter.com/")) {
            val match = Regex("""(?:x\.com|twitter\.com)/([^/\s]+)/status/(\d+)""", RegexOption.IGNORE_CASE).find(url)
            if (match != null) {
                runCatching {
                    val user = match.groupValues[1]
                    val id = match.groupValues[2]
                    val json = JSONObject(httpGetText(context, "https://api.vxtwitter.com/$user/status/$id", false))
                    title = json.optString("text").takeIf { it.isNotBlank() }
                    author = json.optString("user_name").takeIf { it.isNotBlank() } ?: "@$user"
                    val mediaExt = json.optJSONArray("media_extended")
                    var hasVideo = false
                    var hasImage = false
                    if (mediaExt != null) {
                        for (i in 0 until mediaExt.length()) {
                            val item = mediaExt.getJSONObject(i)
                            val type = item.optString("type").lowercase()
                            val imgUrl = item.optString("url")
                            val thumb = item.optString("thumbnail_url")
                            if (type == "image" && imgUrl.startsWith("http")) {
                                hasImage = true
                                galleryUrls.add(imgUrl)
                                if (thumbUrl == null) thumbUrl = imgUrl
                            } else if (type == "video" || type == "gif") {
                                hasVideo = true
                                if (thumbUrl == null && thumb.startsWith("http")) {
                                    thumbUrl = thumb
                                }
                            }
                        }
                    }
                    if (hasImage && !hasVideo) {
                        suggestedType = MediaType.IMAGE
                    } else if (hasVideo) {
                        suggestedType = MediaType.VIDEO
                    }
                }
            }
        }

        // 5. Generic HTML OpenGraph + Instagram/Threads/Facebook detection
        if (title == null || thumbUrl == null || galleryUrls.isEmpty()) {
            runCatching {
                val html = httpGetText(context, url, useCookies = true)
                if (title == null) {
                    title = extractMeta(html, "og:title")
                        ?: extractMeta(html, "twitter:title")
                        ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                            .find(html)?.groupValues?.getOrNull(1)?.trim()
                }
                val hasOgVideo = extractMeta(html, "og:video") != null ||
                    extractMeta(html, "og:video:url") != null ||
                    extractMeta(html, "og:video:secure_url") != null ||
                    html.contains("\"is_video\":true") ||
                    lower.contains("/reel/") || lower.contains("/reels/") || lower.contains("/watch") || lower.contains("/videos/")

                if (galleryUrls.isEmpty()) {
                    Regex(""""display_url"\s*:\s*"(https?:[^"]+)"""").findAll(html).forEach { m ->
                        val cleaned = cleanEscapedUrl(m.groupValues[1])
                        if (cleaned.startsWith("http")) galleryUrls.add(cleaned)
                    }
                }
                if (thumbUrl == null) {
                    thumbUrl = extractMeta(html, "og:image")
                        ?: extractMeta(html, "og:image:secure_url")
                        ?: extractMeta(html, "twitter:image")
                        ?: galleryUrls.firstOrNull()
                }
                if (galleryUrls.isEmpty() && thumbUrl != null) {
                    galleryUrls.add(thumbUrl!!)
                }

                // If it's an Instagram / Threads / Facebook photo post with no video metadata -> suggest IMAGE!
                val isPhotoPostHint = (lower.contains("instagram.com/p/") ||
                    lower.contains("facebook.com/photo") ||
                    lower.contains("fbid=") ||
                    lower.contains("threads.net/") ||
                    lower.contains("threads.com/")) && !hasOgVideo && galleryUrls.isNotEmpty()
                if (isPhotoPostHint && suggestedType == MediaType.VIDEO) {
                    suggestedType = MediaType.IMAGE
                }
            }
        }

        val cleanTitle = title?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
        val cleanThumb = thumbUrl?.let { cleanEscapedUrl(decodeHtmlEntities(it)) }?.takeIf { it.startsWith("http") }
        val bitmap = cleanThumb?.let { downloadBitmap(context, it, maxWidth = 720) }

        LinkPreviewInfo(
            url = url,
            sourceName = sourceName,
            title = cleanTitle,
            author = author,
            thumbnail = bitmap,
            galleryImageUrls = galleryUrls.map { cleanEscapedUrl(decodeHtmlEntities(it)) }.distinct().take(20),
            suggestedMediaType = suggestedType
        )
    }

    suspend fun loadThumbnail(context: Context, imageUrl: String, maxWidth: Int = 360): Bitmap? =
        withContext(Dispatchers.IO) {
            downloadBitmap(context, imageUrl, maxWidth)
        }

    fun detectSourceLabel(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("music.youtube.com") -> "YouTube Music"
            lower.contains("youtube.com") || lower.contains("youtu.be") -> "YouTube"
            lower.contains("tiktok.com") || lower.contains("douyin.com") -> "TikTok"
            lower.contains("facebook.com") || lower.contains("fb.watch") || lower.contains("fb.com") -> "Facebook"
            lower.contains("instagram.com") || lower.contains("instagr.am") -> "Instagram"
            lower.contains("threads.net") || lower.contains("threads.com") -> "Threads"
            lower.contains("x.com") || lower.contains("twitter.com") -> "X (Twitter)"
            lower.contains("soundcloud.com") -> "SoundCloud"
            lower.contains("pinterest.com") || lower.contains("pin.it") -> "Pinterest"
            lower.contains("reddit.com") || lower.contains("redd.it") -> "Reddit"
            lower.contains("vimeo.com") -> "Vimeo"
            lower.contains("bilibili.com") -> "Bilibili"
            else -> runCatching { URI(url).host?.removePrefix("www.")?.removePrefix("m.") }.getOrNull() ?: "Liên kết web"
        }
    }

    private fun extractMeta(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val p1 = Regex("""<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val p2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        return p1.find(html)?.groupValues?.getOrNull(1)
            ?: p2.find(html)?.groupValues?.getOrNull(1)
    }

    private fun httpGetText(context: Context, startUrl: String, useCookies: Boolean): String {
        var currentUrl = startUrl
        repeat(4) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", CHROME_UA)
                setRequestProperty("Accept", "text/html,application/json,*/*")
                if (useCookies) {
                    CookieStorage.getCookieHeaderForUrl(context, currentUrl)?.let {
                        setRequestProperty("Cookie", it)
                    }
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("No redirect location")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                val text = conn.inputStream.bufferedReader().use { reader ->
                    val buf = CharArray(128 * 1024)
                    val len = reader.read(buf)
                    if (len > 0) String(buf, 0, len) else ""
                }
                conn.disconnect()
                return text
            }
        }
        return ""
    }

    private fun downloadBitmap(context: Context, imageUrl: String, maxWidth: Int): Bitmap? = runCatching {
        val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", CHROME_UA)
            CookieStorage.getCookieHeaderForUrl(context, imageUrl)?.let {
                setRequestProperty("Cookie", it)
            }
        }
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            return null
        }
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        if (bytes.isEmpty()) return null

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxWidth) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()

    private fun cleanEscapedUrl(raw: String): String {
        return raw
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .trim()
    }

    private fun decodeHtmlEntities(text: String): String {
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#x27;", "'")
            .replace("\\u0026", "&")
    }
}
