package com.congdu.downloadall.data

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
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

sealed interface SearchPageCursor {
    data class YouTube(
        val apiKey: String,
        val clientVersion: String,
        val continuationToken: String
    ) : SearchPageCursor

    data class TikTok(
        val query: String,
        val nextFirst: Int
    ) : SearchPageCursor
}

data class MediaSearchPage(
    val items: List<MediaSearchResult>,
    val nextCursor: SearchPageCursor?
)

/**
 * Zero-overhead YouTube & TikTok search engine with true multi-page pagination ("Tải thêm")
 * directly from the Home screen input bar.
 */
object MediaSearchEngine {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val suggestCache = LruCache<String, List<String>>(40)

    /**
     * Fetches live YouTube search autocomplete suggestions (<100ms, cached in memory).
     */
    suspend fun fetchSuggestions(query: String, limit: Int = 7): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val cacheKey = trimmed.lowercase()
        suggestCache.get(cacheKey)?.let { return@withContext it.take(limit) }

        val fetched = runCatching {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=vi&q=$encoded"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
            conn.disconnect()

            if (body.isNullOrBlank()) return@runCatching emptyList()
            val root = JSONArray(body)
            val arr = root.optJSONArray(1) ?: return@runCatching emptyList()
            val out = ArrayList<String>(minOf(arr.length(), limit))
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotBlank() && !s.equals(trimmed, ignoreCase = true)) {
                    out.add(s)
                    if (out.size >= limit) break
                }
            }
            out
        }.getOrDefault(emptyList())

        if (fetched.isNotEmpty()) {
            suggestCache.put(cacheKey, fetched)
        }
        fetched
    }

    suspend fun searchPage(
        query: String,
        source: SearchSource,
        cursor: SearchPageCursor? = null
    ): Result<MediaSearchPage> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() && cursor == null) {
            return@withContext Result.success(MediaSearchPage(emptyList(), null))
        }
        runCatching {
            when (source) {
                SearchSource.YOUTUBE -> {
                    val ytCursor = cursor as? SearchPageCursor.YouTube
                    if (ytCursor == null) {
                        searchYouTubeInitial(trimmed)
                    } else {
                        searchYouTubeContinuation(ytCursor)
                    }
                }

                SearchSource.TIKTOK -> {
                    val ttCursor = cursor as? SearchPageCursor.TikTok
                    if (ttCursor == null) {
                        searchTikTokPage(trimmed, first = 1)
                    } else {
                        searchTikTokPage(ttCursor.query, first = ttCursor.nextFirst)
                    }
                }
            }
        }
    }

    private fun searchYouTubeInitial(query: String): MediaSearchPage {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.youtube.com/results?search_query=$encoded"
        val html = httpGet(url)

        val jsonText = extractYtInitialDataJson(html) ?: return MediaSearchPage(emptyList(), null)
        val root = JSONObject(jsonText)
        val results = mutableListOf<MediaSearchResult>()
        val seenIds = HashSet<String>()
        collectYouTubeVideoRenderers(root, results, seenIds, limit = 30)

        val apiKey = Regex(""""INNERTUBE_API_KEY"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
        val clientVer = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)
            ?: "2.20250101.00.00"
        val contToken = extractYouTubeContinuationToken(root)

        val nextCursor = if (!apiKey.isNullOrBlank() && !contToken.isNullOrBlank()) {
            SearchPageCursor.YouTube(
                apiKey = apiKey,
                clientVersion = clientVer,
                continuationToken = contToken
            )
        } else null

        return MediaSearchPage(items = results, nextCursor = nextCursor)
    }

    private fun searchYouTubeContinuation(cursor: SearchPageCursor.YouTube): MediaSearchPage {
        val payload = JSONObject().apply {
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject().apply {
                        put("clientName", "WEB")
                        put("clientVersion", cursor.clientVersion)
                        put("hl", "vi")
                        put("gl", "VN")
                    }
                )
            )
            put("continuation", cursor.continuationToken)
        }.toString()

        val conn = (URL("https://www.youtube.com/youtubei/v1/search?key=${cursor.apiKey}").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
        val responseText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()

        val root = JSONObject(responseText)
        val results = mutableListOf<MediaSearchResult>()
        val seenIds = HashSet<String>()
        collectYouTubeVideoRenderers(root, results, seenIds, limit = 30)

        val nextToken = extractYouTubeContinuationToken(root)
        val nextCursor = if (!nextToken.isNullOrBlank() && results.isNotEmpty()) {
            cursor.copy(continuationToken = nextToken)
        } else null

        return MediaSearchPage(items = results, nextCursor = nextCursor)
    }

    private fun extractYouTubeContinuationToken(node: Any?): String? {
        if (node == null) return null
        when (node) {
            is JSONObject -> {
                val cir = node.optJSONObject("continuationItemRenderer")
                if (cir != null) {
                    val token = cir.optJSONObject("continuationEndpoint")
                        ?.optJSONObject("continuationCommand")
                        ?.optString("token")
                        ?.takeIf { it.isNotBlank() }
                    if (token != null) return token
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = extractYouTubeContinuationToken(node.opt(keys.next()))
                    if (found != null) return found
                }
            }

            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = extractYouTubeContinuationToken(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun extractYtInitialDataJson(html: String): String? {
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ")
        for (marker in markers) {
            val startIdx = html.indexOf(marker)
            if (startIdx < 0) continue
            val jsonStart = startIdx + marker.length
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

    private fun searchTikTokPage(query: String, first: Int): MediaSearchPage {
        val pageSize = 35
        val results = mutableListOf<MediaSearchResult>()
        val seenIds = HashSet<String>()

        val encoded = URLEncoder.encode("tiktok $query", "UTF-8")
        val primaryUrl = "https://www.bing.com/videos/asyncv2?q=$encoded&async=content&first=$first&count=$pageSize&mmasync=1"
        val html = httpGet(primaryUrl)
        parseBingTikTokCards(html, results, seenIds, maxCount = 30)

        // On page 1, if too few TikTok cards matched, also check explicit site:tiktok.com
        if (first == 1 && results.size < 6) {
            runCatching {
                val siteEncoded = URLEncoder.encode("site:tiktok.com $query", "UTF-8")
                val fallbackHtml = httpGet("https://www.bing.com/videos/search?q=$siteEncoded")
                parseBingTikTokCards(fallbackHtml, results, seenIds, maxCount = 30)
            }
        }

        val nextFirst = first + pageSize
        val nextCursor = if (results.isNotEmpty() && nextFirst <= 250) {
            SearchPageCursor.TikTok(query = query, nextFirst = nextFirst)
        } else null

        return MediaSearchPage(items = results, nextCursor = nextCursor)
    }

    private fun parseBingTikTokCards(
        html: String,
        results: MutableList<MediaSearchResult>,
        seenIds: MutableSet<String>,
        maxCount: Int
    ) {
        val cardRegex = Regex(
            """mmeta="([^"]+)"[^>]*>\s*<a[^>]*aria-label="([^"]*)"""",
            RegexOption.IGNORE_CASE
        )
        val urlIdRegex = Regex("""tiktok\.com/@([^/?#\s]+)/(video|photo)/(\d+)""", RegexOption.IGNORE_CASE)

        for (match in cardRegex.findAll(html)) {
            if (results.size >= maxCount) break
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

        // Fallback if Bing alters aria-label markup: parse mmeta JSON directly
        if (results.size < 4) {
            val mmetaOnlyRegex = Regex("""mmeta="([^"]+)"""", RegexOption.IGNORE_CASE)
            for (match in mmetaOnlyRegex.findAll(html)) {
                if (results.size >= maxCount) break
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
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
        }
        val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        return html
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
