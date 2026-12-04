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
        val encoded = URLEncoder.encode("site:tiktok.com $query", "UTF-8")
        val url = "https://www.bing.com/videos/search?q=$encoded"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
        }
        val html = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val results = mutableListOf<MediaSearchResult>()
        val seenIds = HashSet<String>()

        // Each Bing Video card has mmeta="{...murl, turl...}" followed by aria-label="Title · Thời lượng: ... · tải lên bởi user"
        val cardRegex = Regex(
            """mmeta="([^"]+)"[^>]*>\s*<a[^>]*aria-label="([^"]*)"""",
            RegexOption.IGNORE_CASE
        )
        val urlIdRegex = Regex("""tiktok\.com/@([^/?#\s]+)/(video|photo)/(\d+)""", RegexOption.IGNORE_CASE)

        for (match in cardRegex.findAll(html)) {
            if (results.size >= 12) break
            val mmetaRaw = decodeHtml(match.groupValues[1])
            val ariaLabel = decodeHtml(match.groupValues[2])

            val json = runCatching { JSONObject(mmetaRaw) }.getOrNull() ?: continue
            val murl = json.optString("murl").ifBlank { json.optString("pgurl") }
            val idMatch = urlIdRegex.find(murl) ?: continue

            val userHandle = idMatch.groupValues[1]
            val kindSegment = idMatch.groupValues[2].lowercase()
            val videoId = idMatch.groupValues[3]
            if (!seenIds.add(videoId)) continue

            val turl = json.optString("turl").takeIf { it.startsWith("http") }
            val parts = ariaLabel.split("·").map { it.trim() }.filter { it.isNotEmpty() }
            val title = parts.firstOrNull()
                ?.replace(Regex("""\s*từ\s+TikTok$""", RegexOption.IGNORE_CASE), "")
                ?.trim()
                ?.ifBlank { "TikTok @$userHandle" }
                ?: "TikTok @$userHandle"

            val durationPart = parts.firstOrNull {
                it.contains("Thời lượng", ignoreCase = true) ||
                    it.contains("Duration", ignoreCase = true) ||
                    Regex("""\d+:\d+""").containsMatchIn(it)
            }?.replace(Regex("""^(?:Thời lượng|Duration)\s*:\s*""", RegexOption.IGNORE_CASE), "")?.trim().orEmpty()

            val isPhoto = kindSegment == "photo"
            results.add(
                MediaSearchResult(
                    id = videoId,
                    title = title,
                    author = "@$userHandle",
                    durationText = if (isPhoto) "Ảnh" else durationPart,
                    thumbnailUrl = turl,
                    videoUrl = murl,
                    source = SearchSource.TIKTOK,
                    isPhotoPost = isPhoto
                )
            )
        }

        // Resilient fallback if Bing alters aria-label markup: parse mmeta JSON directly
        if (results.isEmpty()) {
            val mmetaOnlyRegex = Regex("""mmeta="([^"]+)"""", RegexOption.IGNORE_CASE)
            for (match in mmetaOnlyRegex.findAll(html)) {
                if (results.size >= 12) break
                val json = runCatching { JSONObject(decodeHtml(match.groupValues[1])) }.getOrNull() ?: continue
                val murl = json.optString("murl").ifBlank { json.optString("pgurl") }
                val idMatch = urlIdRegex.find(murl) ?: continue
                val userHandle = idMatch.groupValues[1]
                val kindSegment = idMatch.groupValues[2].lowercase()
                val videoId = idMatch.groupValues[3]
                if (!seenIds.add(videoId)) continue
                val turl = json.optString("turl").takeIf { it.startsWith("http") }
                val isPhoto = kindSegment == "photo"
                results.add(
                    MediaSearchResult(
                        id = videoId,
                        title = json.optString("title").ifBlank { "TikTok @$userHandle" },
                        author = "@$userHandle",
                        durationText = if (isPhoto) "Ảnh" else "",
                        thumbnailUrl = turl,
                        videoUrl = murl,
                        source = SearchSource.TIKTOK,
                        isPhotoPost = isPhoto
                    )
                )
            }
        }

        return results
    }

    private fun decodeHtml(s: String): String {
        return s
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
