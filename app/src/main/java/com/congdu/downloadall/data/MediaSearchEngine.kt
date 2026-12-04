package com.congdu.downloadall.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class SearchSource(val label: String) {
    YOUTUBE("YouTube"),
    TIKTOK("TikTok")
}

data class MediaSearchResult(
    val id: String,
    val title: String,
    val author: String,
    val durationText: String,
    val thumbnailUrl: String?,
    val videoUrl: String,
    val source: SearchSource,
    val isPhotoPost: Boolean = false
)

/**
 * Zero-overhead YouTube & TikTok search engine for searching songs/videos directly by name
 * from the Home screen input bar.
 */
object MediaSearchEngine {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    suspend fun search(query: String, source: SearchSource): Result<List<MediaSearchResult>> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
            runCatching {
                when (source) {
                    SearchSource.YOUTUBE -> searchYouTube(trimmed)
                    SearchSource.TIKTOK -> searchTikTok(trimmed)
                }
            }
        }

    private fun searchYouTube(query: String): List<MediaSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
        }
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val jsonText = extractYtInitialDataJson(html) ?: return emptyList()
        val root = JSONObject(jsonText)
        val results = mutableListOf<MediaSearchResult>()
        val seenIds = HashSet<String>()

        collectYouTubeVideoRenderers(root, results, seenIds, limit = 12)
        return results
    }

    private fun extractYtInitialDataJson(html: String): String? {
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ")
        for (marker in markers) {
            val startIdx = html.indexOf(marker)
            if (startIdx < 0) continue
            val jsonStart = startIdx + marker.length
            // Find balanced JSON object end
            var depth = 0
            var inString = false
            var escaped = false
            for (i in jsonStart until html.length) {
                val c = html[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                return html.substring(jsonStart, i + 1)
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun collectYouTubeVideoRenderers(
        node: Any?,
        out: MutableList<MediaSearchResult>,
        seenIds: MutableSet<String>,
        limit: Int
    ) {
        if (out.size >= limit || node == null) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer")
                if (vr != null) {
                    val videoId = vr.optString("videoId")
                    if (videoId.length == 11 && seenIds.add(videoId)) {
                        val title = readRunsText(vr.optJSONObject("title")) ?: "YouTube Video"
                        val author = readRunsText(vr.optJSONObject("ownerText"))
                            ?: readRunsText(vr.optJSONObject("longBylineText"))
                            ?: "YouTube"
                        val duration = vr.optJSONObject("lengthText")?.optString("simpleText").orEmpty()
                        out.add(
                            MediaSearchResult(
                                id = videoId,
                                title = title,
                                author = author,
                                durationText = duration,
                                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg",
                                videoUrl = "https://www.youtube.com/watch?v=$videoId",
                                source = SearchSource.YOUTUBE
                            )
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    collectYouTubeVideoRenderers(node.opt(keys.next()), out, seenIds, limit)
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectYouTubeVideoRenderers(node.opt(i), out, seenIds, limit)
                }
            }
        }
    }

    private fun readRunsText(obj: JSONObject?): String? {
        if (obj == null) return null
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return null
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim().takeIf { it.isNotBlank() }
    }

    private fun searchTikTok(query: String): List<MediaSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.tikwm.com/api/feed/search?keywords=$encoded&count=12&cursor=0"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", MOBILE_UA)
            setRequestProperty("Accept", "application/json")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val root = JSONObject(body)
        if (root.optInt("code", -1) != 0) return emptyList()
        val videos = root.optJSONObject("data")?.optJSONArray("videos") ?: return emptyList()

        val results = mutableListOf<MediaSearchResult>()
        for (i in 0 until videos.length()) {
            val item = videos.optJSONObject(i) ?: continue
            val videoId = item.optString("video_id").ifBlank { item.optString("id") }
            if (videoId.isBlank()) continue

            val title = item.optString("title").trim().ifBlank { "TikTok #$videoId" }
            val authorObj = item.optJSONObject("author")
            val uniqueId = authorObj?.optString("unique_id").orEmpty()
            val nickname = authorObj?.optString("nickname")?.takeIf { it.isNotBlank() }
                ?: uniqueId.takeIf { it.isNotBlank() }?.let { "@$it" }
                ?: "TikTok"
            val durSec = item.optInt("duration", 0)
            val durationText = if (durSec > 0) "%02d:%02d".format(durSec / 60, durSec % 60) else ""
            val cover = normalizeTikwm(item.optString("cover").ifBlank { item.optString("origin_cover") })
            val imagesArr = item.optJSONArray("images")
            val isPhoto = imagesArr != null && imagesArr.length() > 0
            val canonicalUrl = if (uniqueId.isNotBlank()) {
                if (isPhoto) "https://www.tiktok.com/@$uniqueId/photo/$videoId"
                else "https://www.tiktok.com/@$uniqueId/video/$videoId"
            } else {
                "https://www.tiktok.com/t/$videoId"
            }

            results.add(
                MediaSearchResult(
                    id = videoId,
                    title = title,
                    author = nickname,
                    durationText = if (isPhoto) "${imagesArr!!.length()} ảnh" else durationText,
                    thumbnailUrl = cover,
                    videoUrl = canonicalUrl,
                    source = SearchSource.TIKTOK,
                    isPhotoPost = isPhoto
                )
            )
        }
        return results
    }

    private fun normalizeTikwm(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isBlank()) return null
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.startsWith("/") -> "https://www.tikwm.com$t"
            else -> null
        }
    }
}
