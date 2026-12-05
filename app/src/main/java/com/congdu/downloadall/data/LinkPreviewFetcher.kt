package com.congdu.downloadall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.EngineState
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    // Byte-aware 6 MB LRU cache + max-4 concurrency limiter so Search & Photo Grids never re-fetch or spike 30 HTTP sockets
    private val remoteThumbCache = object : LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val thumbFetchSemaphore = Semaphore(permits = 4)
    private const val CRAWLER_UA =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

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

    private data class FetchedPage(
        val finalUrl: String,
        val body: String
    )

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

        // 2. YouTube / YouTube Music oEmbed + guaranteed ytimg thumbnail
        if (lower.contains("youtube.com") || lower.contains("youtu.be")) {
            if (lower.contains("music.youtube.com")) {
                suggestedType = MediaType.AUDIO
            }
            runCatching {
                val encoded = URLEncoder.encode(url, "UTF-8")
                val json = JSONObject(
                    httpGetPage(context, "https://www.youtube.com/oembed?url=$encoded&format=json", useCookies = false).body
                )
                title = json.optString("title").takeIf { it.isNotBlank() }
                author = json.optString("author_name").takeIf { it.isNotBlank() }
                thumbUrl = json.optString("thumbnail_url").takeIf { it.startsWith("http") }
            }
            val vid = Regex("""(?:v=|/shorts/|/live/|/v/|youtu\.be/|/embed/)([a-zA-Z0-9_-]{11})""")
                .find(url)?.groupValues?.getOrNull(1)
            if (!vid.isNullOrBlank()) {
                val hq = "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                if (thumbUrl == null) thumbUrl = hq
                galleryUrls.add("https://i.ytimg.com/vi/$vid/maxresdefault.jpg")
            } else if (thumbUrl != null) {
                galleryUrls.add(thumbUrl!!)
            }
        }

        // 3. TikTok (Photo Slideshow vs Video + oEmbed fallback)
        if (lower.contains("tiktok.com")) {
            TikTokDownloader.fetchMeta(url)?.let { meta ->
                title = meta.title.takeIf { it.isNotBlank() }
                author = meta.author
                thumbUrl = meta.coverUrl ?: meta.imageUrls.firstOrNull()
                if (meta.imageUrls.isNotEmpty()) {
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
                    val json = JSONObject(
                        httpGetPage(context, "https://www.tiktok.com/oembed?url=$encoded", useCookies = false).body
                    )
                    title = title ?: json.optString("title").takeIf { it.isNotBlank() }
                    author = author ?: json.optString("author_name").takeIf { it.isNotBlank() }
                    thumbUrl = json.optString("thumbnail_url").takeIf { it.startsWith("http") }
                    thumbUrl?.let { galleryUrls.add(it) }
                }
            }
        }

        // 4. X / Twitter — fxtwitter FIRST (reliable 200 OK), then vxtwitter fallback
        if (lower.contains("x.com/") || lower.contains("twitter.com/")) {
            val match = Regex("""(?:x\.com|twitter\.com)/([^/\s]+)/status/(\d+)""", RegexOption.IGNORE_CASE).find(url)
            if (match != null) {
                val user = match.groupValues[1]
                val id = match.groupValues[2]

                // 4a. Primary: api.fxtwitter.com
                runCatching {
                    val body = httpGetPage(context, "https://api.fxtwitter.com/$user/status/$id", useCookies = false).body
                    val tweet = JSONObject(body).optJSONObject("tweet")
                    if (tweet != null) {
                        title = tweet.optString("text").takeIf { it.isNotBlank() }
                        val authorObj = tweet.optJSONObject("author")
                        author = authorObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "@$user"
                        val media = tweet.optJSONObject("media")
                        var hasVideo = false
                        var hasImage = false

                        val allMedia = media?.optJSONArray("all")
                        if (allMedia != null) {
                            for (i in 0 until allMedia.length()) {
                                val item = allMedia.getJSONObject(i)
                                val type = item.optString("type").lowercase()
                                val mediaUrl = item.optString("url")
                                val thumb = item.optString("thumbnail_url")
                                if (type == "photo" || type == "image") {
                                    if (mediaUrl.startsWith("http")) {
                                        hasImage = true
                                        galleryUrls.add(mediaUrl)
                                        if (thumbUrl == null) thumbUrl = mediaUrl
                                    }
                                } else if (type == "video" || type == "gif") {
                                    hasVideo = true
                                    if (thumbUrl == null && thumb.startsWith("http")) {
                                        thumbUrl = thumb
                                    }
                                }
                            }
                        } else {
                            val photos = media?.optJSONArray("photos")
                            if (photos != null) {
                                for (i in 0 until photos.length()) {
                                    val imgUrl = photos.getJSONObject(i).optString("url")
                                    if (imgUrl.startsWith("http")) {
                                        hasImage = true
                                        galleryUrls.add(imgUrl)
                                        if (thumbUrl == null) thumbUrl = imgUrl
                                    }
                                }
                            }
                            val videos = media?.optJSONArray("videos")
                            if (videos != null) {
                                for (i in 0 until videos.length()) {
                                    hasVideo = true
                                    val thumb = videos.getJSONObject(i).optString("thumbnail_url")
                                    if (thumbUrl == null && thumb.startsWith("http")) {
                                        thumbUrl = thumb
                                    }
                                }
                            }
                        }
                        if (thumbUrl == null) {
                            val avatar = authorObj?.optString("avatar_url").orEmpty()
                            if (avatar.startsWith("http")) thumbUrl = avatar
                        }
                        if (hasImage && !hasVideo) {
                            suggestedType = MediaType.IMAGE
                        } else if (hasVideo) {
                            suggestedType = MediaType.VIDEO
                        }
                    }
                }

                // 4b. Secondary fallback: api.vxtwitter.com
                if (thumbUrl == null && title == null) {
                    runCatching {
                        val body = httpGetPage(context, "https://api.vxtwitter.com/$user/status/$id", useCookies = false).body
                        val json = JSONObject(body)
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
        }

        // 5. Facebook dedicated preview extractor (Watch, Reels, Share links, fb.watch, Photos)
        if (lower.contains("facebook.com") || lower.contains("fb.watch") || lower.contains("fb.com")) {
            val fbPages = mutableListOf<FetchedPage>()
            runCatching {
                fbPages.add(httpGetPage(context, url, useCookies = true, userAgent = DESKTOP_UA, maxChars = 1_200_000))
            }
            var resolvedLower = fbPages.firstOrNull()?.finalUrl?.lowercase() ?: lower
            var combinedHtml = fbPages.firstOrNull()?.body.orEmpty()

            title = extractMeta(combinedHtml, "og:title")
                ?: extractMeta(combinedHtml, "twitter:title")
                ?: extractHtmlTitle(combinedHtml)

            thumbUrl = extractFacebookThumbnail(combinedHtml, resolvedLower, galleryUrls)

            // Fallback: try social crawler UA (often exposes clean og:image on share links)
            if (thumbUrl == null || title.isNullOrBlank()) {
                runCatching {
                    val crawlerPage = httpGetPage(context, url, useCookies = false, userAgent = CRAWLER_UA, maxChars = 600_000)
                    resolvedLower = crawlerPage.finalUrl.lowercase()
                    if (title.isNullOrBlank()) {
                        title = extractMeta(crawlerPage.body, "og:title")
                            ?: extractMeta(crawlerPage.body, "twitter:title")
                    }
                    if (thumbUrl == null) {
                        thumbUrl = extractFacebookThumbnail(crawlerPage.body, resolvedLower, galleryUrls)
                    }
                    if (combinedHtml.isBlank()) combinedHtml = crawlerPage.body
                }
            }

            val isFbVideo = resolvedLower.contains("/reel") ||
                resolvedLower.contains("/watch") ||
                resolvedLower.contains("/videos/") ||
                resolvedLower.contains("fb.watch") ||
                resolvedLower.contains("/share/r/") ||
                resolvedLower.contains("/share/v/") ||
                combinedHtml.contains("\"playable_url\"") ||
                combinedHtml.contains("\"browser_native_sd_url\"") ||
                combinedHtml.contains("t15.5256-10")
            val isFbPhoto = (resolvedLower.contains("/photo") ||
                resolvedLower.contains("fbid=") ||
                resolvedLower.contains("/share/p/")) && !isFbVideo
            suggestedType = if (isFbPhoto && galleryUrls.isNotEmpty()) MediaType.IMAGE else MediaType.VIDEO
            if (galleryUrls.isEmpty() && thumbUrl != null) {
                galleryUrls.add(thumbUrl!!)
            }
        }

        // 6. Instagram dedicated preview extractor (Embed endpoint works without login!)
        if (lower.contains("instagram.com") || lower.contains("instagr.am")) {
            val igMatch = Regex("""instagram\.com/(p|reel|reels|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE).find(url)
            if (igMatch != null) {
                val igKind = igMatch.groupValues[1].lowercase()
                val shortcode = igMatch.groupValues[2]
                runCatching {
                    val embedUrl = "https://www.instagram.com/$igKind/$shortcode/embed/captioned/"
                    val embedHtml = httpGetPage(context, embedUrl, useCookies = true, userAgent = DESKTOP_UA, maxChars = 500_000).body
                    val embedThumb = extractInstagramEmbedThumbnail(embedHtml)
                    if (embedThumb != null) {
                        thumbUrl = embedThumb
                        galleryUrls.add(embedThumb)
                    }
                    val embedAuthor = Regex("""class="UsernameText"[^>]*>([^<]+)<""").find(embedHtml)?.groupValues?.getOrNull(1)
                    if (!embedAuthor.isNullOrBlank()) author = "@${embedAuthor.trim()}"
                    val embedCaption = Regex("""class="Caption"[^>]*>.*?<a[^>]*>[^<]*</a>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
                        .find(embedHtml)?.groupValues?.getOrNull(1)
                        ?.replace(Regex("<[^>]+>"), " ")
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                    if (!embedCaption.isNullOrBlank()) title = embedCaption.take(140)
                    val isVideoPost = igKind == "reel" || igKind == "reels" || igKind == "tv" ||
                        embedHtml.contains("EmbeddedMediaVideo") || embedHtml.contains("\"is_video\":true")
                    suggestedType = if (!isVideoPost && igKind == "p") MediaType.IMAGE else MediaType.VIDEO
                }
            }
            if (thumbUrl == null) {
                runCatching {
                    val crawlerHtml = httpGetPage(context, url, useCookies = false, userAgent = CRAWLER_UA, maxChars = 500_000).body
                    title = title ?: extractMeta(crawlerHtml, "og:title")
                    thumbUrl = extractValidMetaImage(crawlerHtml)
                        ?: extractDisplayUrls(crawlerHtml).firstOrNull()
                    if (thumbUrl != null) galleryUrls.add(thumbUrl!!)
                }
            }
        }

        // 7. Threads dedicated preview extractor (Crawler UA reliably exposes og:image + og:title)
        if (lower.contains("threads.net") || lower.contains("threads.com")) {
            runCatching {
                val crawlerHtml = httpGetPage(context, url, useCookies = false, userAgent = CRAWLER_UA, maxChars = 700_000).body
                title = title ?: extractMeta(crawlerHtml, "og:description") ?: extractMeta(crawlerHtml, "og:title")
                val isThreadsVideo = extractMeta(crawlerHtml, "og:video") != null ||
                    crawlerHtml.contains("\"video_versions\":[{")
                val imgs = extractDisplayUrls(crawlerHtml)
                galleryUrls.addAll(imgs)
                thumbUrl = thumbUrl ?: extractValidMetaImage(crawlerHtml) ?: imgs.firstOrNull()
                if (galleryUrls.isEmpty() && thumbUrl != null) galleryUrls.add(thumbUrl!!)
                if (!isThreadsVideo && galleryUrls.isNotEmpty()) {
                    suggestedType = MediaType.IMAGE
                }
            }
        }

        // 8. Generic HTML OpenGraph fallback for any other website
        if (title == null || thumbUrl == null) {
            runCatching {
                val page = httpGetPage(context, url, useCookies = true, userAgent = DESKTOP_UA, maxChars = 600_000)
                val html = page.body
                if (title == null) {
                    title = extractMeta(html, "og:title")
                        ?: extractMeta(html, "twitter:title")
                        ?: extractHtmlTitle(html)
                }
                if (galleryUrls.isEmpty()) {
                    galleryUrls.addAll(extractDisplayUrls(html))
                }
                if (thumbUrl == null) {
                    thumbUrl = extractValidMetaImage(html) ?: galleryUrls.firstOrNull()
                }
                if (galleryUrls.isEmpty() && thumbUrl != null) {
                    galleryUrls.add(thumbUrl!!)
                }
            }
        }

        // 9. Universal yt-dlp metadata fallback (covers private/cookie FB Reels, IG Reels, Reddit, Vimeo, SoundCloud, etc.)
        if (thumbUrl == null && DownloadAllApp.engineState.value is EngineState.Ready) {
            runCatching {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--skip-download")
                    addOption("--no-playlist")
                    addOption("--socket-timeout", "8")
                    if (CookieStorage.hasCookies(context)) {
                        addOption("--cookies", CookieStorage.getCookiesFile(context).absolutePath)
                    }
                }
                val info = YoutubeDL.getInstance().getInfo(req)
                if (title.isNullOrBlank()) {
                    title = info.title?.takeIf { it.isNotBlank() }
                }
                if (author.isNullOrBlank()) {
                    author = info.uploader?.takeIf { it.isNotBlank() }
                }
                val ytdlpThumb = info.thumbnail?.takeIf { it.startsWith("http") }
                if (ytdlpThumb != null) {
                    thumbUrl = ytdlpThumb
                    if (galleryUrls.isEmpty()) galleryUrls.add(ytdlpThumb)
                }
            }
        }

        val cleanTitle = title?.let { decodeHtmlEntities(it).trim() }
            ?.takeIf { it.isNotBlank() && !it.equals("Facebook", ignoreCase = true) && !it.equals("Instagram", ignoreCase = true) }
        val cleanAuthor = author?.let { decodeHtmlEntities(it).trim() }?.takeIf { it.isNotBlank() }
        val cleanThumb = thumbUrl?.let { cleanEscapedUrl(decodeHtmlEntities(it)) }?.takeIf { it.startsWith("http") }
        val bitmap = cleanThumb?.let { downloadBitmap(context, it, maxWidth = 720) }

        LinkPreviewInfo(
            url = url,
            sourceName = sourceName,
            title = cleanTitle,
            author = cleanAuthor,
            thumbnail = bitmap,
            galleryImageUrls = galleryUrls.map { cleanEscapedUrl(decodeHtmlEntities(it)) }.distinct().take(20),
            suggestedMediaType = suggestedType
        )
    }

    suspend fun loadThumbnail(context: Context, imageUrl: String, maxWidth: Int = 360): Bitmap? {
        val cacheKey = "$maxWidth|$imageUrl"
        remoteThumbCache.get(cacheKey)?.let { return it }
        return thumbFetchSemaphore.withPermit {
            remoteThumbCache.get(cacheKey)?.let { return@withPermit it }
            val loaded = withContext(Dispatchers.IO) {
                downloadBitmap(context, imageUrl, maxWidth)
            }
            if (loaded != null) {
                remoteThumbCache.put(cacheKey, loaded)
            }
            loaded
        }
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

    private fun extractFacebookThumbnail(
        html: String,
        resolvedUrlLower: String,
        galleryOut: MutableSet<String>
    ): String? {
        // 1. Valid og:image / twitter:image (filtering out generic Facebook logo icons)
        val metaImg = extractValidMetaImage(html)
        if (metaImg != null) {
            galleryOut.add(metaImg)
            return metaImg
        }

        // 2. Embedded Facebook JSON video thumbnail fields
        val jsonPatterns = listOf(
            Regex(""""preferred_thumbnail"\s*:\s*\{\s*"image"\s*:\s*\{\s*"uri"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""thumbnailImage"\s*:\s*\{\s*"uri"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""first_frame_thumbnail"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""video_thumbnail"\s*:\s*\{\s*"uri"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""previewImage"\s*:\s*\{\s*"uri"\s*:\s*"(https?:[^"]+)"""")
        )
        for (pattern in jsonPatterns) {
            val found = pattern.find(html)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) {
                val cleaned = cleanEscapedUrl(decodeHtmlEntities(found))
                if (cleaned.startsWith("http") && !isGenericBrandIcon(cleaned)) {
                    galleryOut.add(cleaned)
                    return cleaned
                }
            }
        }

        // 3. Facebook <link rel="preload" as="image" href="https://scontent...fbcdn.net/v/t15.5256-10/..."> (Video poster!)
        val preloadRegex = Regex("""<link[^>]+rel=["']preload["'][^>]+href=["'](https://scontent[^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
        val preloadUrls = preloadRegex.findAll(html).map { cleanEscapedUrl(decodeHtmlEntities(it.groupValues[1])) }.toList()
        val videoPosterPreload = preloadUrls.firstOrNull { it.contains("t15.5256-10") }
        if (videoPosterPreload != null) {
            galleryOut.add(videoPosterPreload)
            return videoPosterPreload
        }

        // 4. Direct t15.5256-10 (Facebook video thumbnail CDN bucket) anywhere in HTML/JSON
        val t15Regex = Regex("""https?:\\?/\\?/scontent[^"'\s<>\\]+t15\.5256-10[^"'\s<>]+""")
        val firstVideoThumb = t15Regex.find(html)?.value?.let { cleanEscapedUrl(decodeHtmlEntities(it)) }
        if (!firstVideoThumb.isNullOrBlank()) {
            galleryOut.add(firstVideoThumb)
            return firstVideoThumb
        }

        // 5. Facebook Photo CDN images (t39.30808-6 or t51.2885-15) for photo posts
        val photoRegex = Regex("""https?:\\?/\\?/scontent[^"'\s<>\\]+(?:t39\.30808-6|t51\.2885-15)[^"'\s<>]+""")
        val photos = photoRegex.findAll(html)
            .map { cleanEscapedUrl(decodeHtmlEntities(it.value)) }
            .filter { !isGenericBrandIcon(it) }
            .distinct()
            .take(12)
            .toList()
        if (photos.isNotEmpty()) {
            galleryOut.addAll(photos)
            return photos.first()
        }

        // 6. Any preload scontent image (e.g., author/post cover) as last HTML fallback
        if (!resolvedUrlLower.contains("/login")) {
            val anyPreload = preloadUrls.firstOrNull { !isGenericBrandIcon(it) }
            if (anyPreload != null) return anyPreload
        }

        return null
    }

    private fun extractInstagramEmbedThumbnail(html: String): String? {
        val patterns = listOf(
            Regex("""class="EmbeddedMediaImage"[^>]+src="([^"]+)"""", RegexOption.IGNORE_CASE),
            Regex("""src="(https://[^"]*cdninstagram\.com/[^"]+)"[^>]*class="EmbeddedMediaImage"""", RegexOption.IGNORE_CASE),
            Regex(""""display_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""thumbnail_src"\s*:\s*"(https?:[^"]+)"""")
        )
        for (p in patterns) {
            val found = p.find(html)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) {
                val cleaned = cleanEscapedUrl(decodeHtmlEntities(found))
                if (cleaned.startsWith("http") && !isGenericBrandIcon(cleaned)) return cleaned
            }
        }
        return extractValidMetaImage(html)
    }

    private fun extractDisplayUrls(html: String): List<String> {
        val out = LinkedHashSet<String>()
        Regex(""""display_url"\s*:\s*"(https?:[^"]+)"""").findAll(html).forEach { m ->
            val cleaned = cleanEscapedUrl(decodeHtmlEntities(m.groupValues[1]))
            if (cleaned.startsWith("http") && !isGenericBrandIcon(cleaned)) out.add(cleaned)
        }
        return out.toList()
    }

    private fun extractValidMetaImage(html: String): String? {
        val candidates = listOfNotNull(
            extractMeta(html, "og:image:secure_url"),
            extractMeta(html, "og:image"),
            extractMeta(html, "twitter:image:src"),
            extractMeta(html, "twitter:image")
        )
        return candidates
            .map { cleanEscapedUrl(decodeHtmlEntities(it)) }
            .firstOrNull { it.startsWith("http") && !isGenericBrandIcon(it) }
    }

    private fun isGenericBrandIcon(imageUrl: String): Boolean {
        val lower = imageUrl.lowercase()
        return lower.contains("static.xx.fbcdn.net") ||
            lower.contains("facebook.com/images/fb_icon") ||
            lower.contains("/rsrc.php/") ||
            lower.contains("static.cdninstagram.com/rsrc.php") ||
            lower.endsWith(".ico") ||
            lower.endsWith(".svg")
    }

    private fun extractHtmlTitle(html: String): String? {
        return Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractMeta(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val p1 = Regex("""<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val p2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        return p1.find(html)?.groupValues?.getOrNull(1)
            ?: p2.find(html)?.groupValues?.getOrNull(1)
    }

    private fun httpGetPage(
        context: Context,
        startUrl: String,
        useCookies: Boolean,
        userAgent: String = DESKTOP_UA,
        maxChars: Int = 600_000
    ): FetchedPage {
        var currentUrl = startUrl
        repeat(8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 9_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,application/json,*/*;q=0.8")
                setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
                setRequestProperty("Sec-Fetch-Mode", "navigate")
                setRequestProperty("Sec-Fetch-Dest", "document")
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
                // Loop until EOF or maxChars so we NEVER truncate after the first TCP packet!
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val sb = StringBuilder()
                    val chunk = CharArray(16 * 1024)
                    var total = 0
                    while (total < maxChars) {
                        val toRead = minOf(chunk.size, maxChars - total)
                        val n = reader.read(chunk, 0, toRead)
                        if (n <= 0) break
                        sb.append(chunk, 0, n)
                        total += n
                    }
                    sb.toString()
                }
                conn.disconnect()
                return FetchedPage(finalUrl = currentUrl, body = text)
            }
        }
        return FetchedPage(finalUrl = currentUrl, body = "")
    }

    private fun downloadBitmap(context: Context, imageUrl: String, maxWidth: Int): Bitmap? = runCatching {
        var currentUrl = imageUrl
        var bytes: ByteArray? = null
        for (hop in 0 until 5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                CookieStorage.getCookieHeaderForUrl(context, currentUrl)?.let {
                    setRequestProperty("Cookie", it)
                }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) return@runCatching null
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                if (code in 200..299) {
                    bytes = conn.inputStream.use { it.readBytes() }
                }
                conn.disconnect()
                break
            }
        }
        val data = bytes ?: return@runCatching null
        if (data.isEmpty()) return@runCatching null

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching null
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxWidth) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(data, 0, data.size, decodeOpts)
    }.getOrNull()

    private fun cleanEscapedUrl(raw: String): String {
        return raw
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("\\/", "/")
            .trim()
    }

    private fun decodeHtmlEntities(text: String): String {
        var out = text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#x27;", "'")
            .replace("&nbsp;", " ")
            .replace("\\u0026", "&")
            .replace("\\n", " ")

        // Decode hex numeric HTML entities (e.g. &#x1ec7; -> ệ, &#xa0; -> space, &#x2022; -> •)
        out = Regex("""&#x([0-9a-fA-F]+);""").replace(out) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && cp > 0) String(Character.toChars(cp)) else m.value
        }
        // Decode decimal numeric HTML entities (e.g. &#064; -> @)
        out = Regex("""&#(\d+);""").replace(out) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp > 0) String(Character.toChars(cp)) else m.value
        }
        return out.replace('\u00A0', ' ')
    }
}
