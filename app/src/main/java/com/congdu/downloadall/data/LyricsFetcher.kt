package com.congdu.downloadall.data

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(
    val timeMs: Int,
    val text: String
)

data class LyricsResult(
    val trackName: String,
    val artistName: String,
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String = "",
    val source: String = "LRCLIB"
) {
    val hasSynced: Boolean get() = syncedLines.isNotEmpty()
    val hasLyrics: Boolean get() = syncedLines.isNotEmpty() || plainLyrics.isNotBlank()
}

/**
 * Lightweight, zero-API-key Lyrics engine powered by LRCLIB (synced LRC + plain lyrics)
 * with Lyrics.ovh fallback and smart YouTube title normalization.
 */
object LyricsFetcher {

    private const val UA = "DownloadAll-Android/2.8 (https://lrclib.net)"
    private val cache = LruCache<String, LyricsResult>(30)

    private val NOISE_PARENS_REGEX = Regex(
        """[\(\[\{][^)\]\}]*(?:official|music\s*video|lyric|lyrics|audio|mv|hd|4k|8k|video|visualizer|prod\.?|remix|cover|live|acoustic|karaoke|beat|sped\s*up|slowed|reverb|full|ver\.?|version|topic|vietsub|engsub)[^)\]\}]*[\)\]\}]""",
        RegexOption.IGNORE_CASE
    )
    private val VIDEO_ID_REGEX = Regex("""\s*\[[a-zA-Z0-9_-]{6,22}]\s*$""")
    private val EXTRA_TAG_REGEX = Regex(
        """\b(?:official\s+music\s+video|official\s+video|official\s+audio|official\s+mv|lyric\s+video|lyrics\s+video|music\s+video|vietsub|engsub)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_REGEX = Regex("""\b(?:ft\.?|feat\.?|featuring)\b.*$""", RegexOption.IGNORE_CASE)
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")

    /**
     * Produces a clean default search query from a raw track title & optional artist.
     */
    fun buildDefaultQuery(rawTitle: String, rawArtist: String?): String {
        val cleanedTitle = cleanSongQuery(rawTitle)
        val cleanedArtist = rawArtist
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("Download All", ignoreCase = true) &&
                    !it.equals("YouTube", ignoreCase = true) &&
                    !it.equals("YouTube Music", ignoreCase = true)
            }
            ?.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            ?.replace(Regex("""\s*Official$""", RegexOption.IGNORE_CASE), "")
            ?.trim()
            .orEmpty()

        return when {
            cleanedArtist.isBlank() -> cleanedTitle
            cleanedTitle.contains(cleanedArtist, ignoreCase = true) -> cleanedTitle
            else -> "$cleanedTitle $cleanedArtist"
        }.trim()
    }

    fun cleanSongQuery(raw: String): String {
        var s = raw
            .substringBeforeLast('.')
            .replace(VIDEO_ID_REGEX, "")
            .replace(NOISE_PARENS_REGEX, " ")
            .replace(EXTRA_TAG_REGEX, " ")
        // Keep only left part before pipe `|` if it looks like "Song - Artist | Official MV | ..."
        if (s.contains('|')) {
            val left = s.substringBefore('|').trim()
            if (left.length >= 3) s = left
        }
        return s
            .replace(Regex("""[_•]+"""), " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim(' ', '-', '–', '—', '|', '/', ':')
    }

    suspend fun searchLyrics(
        query: String,
        durationMs: Int = 0
    ): Result<LyricsResult?> = withContext(Dispatchers.IO) {
        val normalized = query.trim().replace(Regex("""\s+"""), " ")
        if (normalized.isBlank()) return@withContext Result.success(null)

        val cacheKey = normalized.lowercase()
        cache.get(cacheKey)?.let { return@withContext Result.success(it) }

        runCatching {
            val durationSec = if (durationMs > 1000) durationMs / 1000.0 else 0.0

            // 1. Primary: LRCLIB full-text search
            var found = queryLrcLib(normalized, durationSec)

            // 2. If query has "Artist - Title" or "Title - Artist", also try structured & title-only searches
            if (found == null) {
                val sepMatch = Regex("""\s[-–—]\s""").find(normalized)
                if (sepMatch != null) {
                    val left = normalized.substring(0, sepMatch.range.first).replace(FEAT_REGEX, "").trim()
                    val right = normalized.substring(sepMatch.range.last + 1).replace(FEAT_REGEX, "").trim()
                    if (left.isNotBlank() && right.isNotBlank()) {
                        found = queryLrcLib("$right $left", durationSec)
                            ?: queryLrcLib(right, durationSec)
                            ?: queryLrcLib(left, durationSec)
                            ?: queryLyricsOvh(left, right)
                            ?: queryLyricsOvh(right, left)
                    }
                }
            }

            if (found != null && found.hasLyrics) {
                cache.put(cacheKey, found)
            }
            found
        }
    }

    private fun queryLrcLib(query: String, targetDurationSec: Double): LyricsResult? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = httpGet("https://lrclib.net/api/search?q=$encoded") ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        if (arr.length() == 0) return null

        var bestResult: LyricsResult? = null
        var bestScore = Int.MIN_VALUE

        val limit = minOf(arr.length(), 10)
        for (i in 0 until limit) {
            val obj = arr.optJSONObject(i) ?: continue
            val syncedRaw = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plainRaw = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val parsedSynced = if (syncedRaw != null) parseLrc(syncedRaw) else emptyList()
            if (parsedSynced.isEmpty() && plainRaw.isBlank()) continue

            val dur = obj.optDouble("duration", 0.0)
            var score = 0
            if (parsedSynced.isNotEmpty()) score += 100
            if (targetDurationSec > 10.0 && dur > 10.0) {
                val diff = abs(dur - targetDurationSec)
                score += when {
                    diff <= 4.0 -> 50
                    diff <= 12.0 -> 25
                    diff <= 30.0 -> 5
                    else -> -20
                }
            }
            // Prefer earlier search rank on ties
            score -= i * 3

            if (score > bestScore) {
                bestScore = score
                bestResult = LyricsResult(
                    trackName = obj.optString("trackName").ifBlank { query },
                    artistName = obj.optString("artistName").orEmpty(),
                    syncedLines = parsedSynced,
                    plainLyrics = plainRaw.trim(),
                    source = "LRCLIB"
                )
            }
        }
        return bestResult
    }

    private fun queryLyricsOvh(artist: String, title: String): LyricsResult? {
        val encArtist = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
        val encTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val body = httpGet("https://api.lyrics.ovh/v1/$encArtist/$encTitle") ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val lyrics = obj.optString("lyrics").trim()
        if (lyrics.isBlank()) return null
        return LyricsResult(
            trackName = title,
            artistName = artist,
            syncedLines = emptyList(),
            plainLyrics = lyrics,
            source = "Lyrics.ovh"
        )
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        raw.lines().forEach { line ->
            val matches = LRC_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = LRC_TAG_REGEX.replace(line, "").trim()
            if (text.isBlank()) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toIntOrNull() ?: 0
                val sec = m.groupValues[2].toIntOrNull() ?: 0
                val fracStr = m.groupValues[3]
                val ms = when (fracStr.length) {
                    0 -> 0
                    1 -> (fracStr.toIntOrNull() ?: 0) * 100
                    2 -> (fracStr.toIntOrNull() ?: 0) * 10
                    else -> fracStr.take(3).toIntOrNull() ?: 0
                }
                val totalMs = (min * 60 + sec) * 1000 + ms
                out.add(LyricLine(timeMs = totalMs, text = text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun httpGet(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val text = if (code in 200..299) {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else null
        conn.disconnect()
        text
    }.getOrNull()
}
