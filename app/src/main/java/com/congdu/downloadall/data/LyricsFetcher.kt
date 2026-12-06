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
    val source: String = "LRCLIB",
    val durationSec: Double = 0.0
) {
    val hasSynced: Boolean get() = syncedLines.isNotEmpty()
    val hasLyrics: Boolean get() = syncedLines.isNotEmpty() || plainLyrics.isNotBlank()
}

/**
 * Lightweight, zero-API-key Lyrics engine powered by LRCLIB (synced LRC + plain lyrics)
 * with Lyrics.ovh fallback, multi-candidate version matching, and smart YouTube title normalization.
 */
object LyricsFetcher {

    private const val UA = "DownloadAll-Android/2.8 (https://lrclib.net)"
    private val cache = LruCache<String, List<LyricsResult>>(30)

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
    private val LRC_OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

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

    suspend fun searchLyricsCandidates(
        query: String,
        durationMs: Int = 0
    ): Result<List<LyricsResult>> = withContext(Dispatchers.IO) {
        val normalized = query.trim().replace(Regex("""\s+"""), " ")
        if (normalized.isBlank()) return@withContext Result.success(emptyList())

        val durationBucket = if (durationMs > 1000) (durationMs / 5000) else 0
        val cacheKey = "${normalized.lowercase()}|$durationBucket"
        cache.get(cacheKey)?.let { return@withContext Result.success(it) }

        runCatching {
            val durationSec = if (durationMs > 1000) durationMs / 1000.0 else 0.0
            val collected = mutableListOf<LyricsResult>()

            // 1. Primary: LRCLIB full-text search (collects top scored candidates)
            collected += queryLrcLibCandidates(normalized, durationSec)

            // 2. If query has "Artist - Title" or "Title - Artist", try structured/split fallback
            if (collected.isEmpty()) {
                val sepMatch = Regex("""\s[-–—]\s""").find(normalized)
                if (sepMatch != null) {
                    val left = normalized.substring(0, sepMatch.range.first).replace(FEAT_REGEX, "").trim()
                    val right = normalized.substring(sepMatch.range.last + 1).replace(FEAT_REGEX, "").trim()
                    if (left.isNotBlank() && right.isNotBlank()) {
                        collected += queryLrcLibCandidates("$right $left", durationSec)
                        if (collected.isEmpty()) collected += queryLrcLibCandidates(right, durationSec)
                        if (collected.isEmpty()) collected += queryLrcLibCandidates(left, durationSec)
                        if (collected.isEmpty()) {
                            (queryLyricsOvh(left, right) ?: queryLyricsOvh(right, left))?.let { collected += it }
                        }
                    }
                }
            }

            val deduped = collected
                .filter { it.hasLyrics }
                .distinctBy { "${it.trackName.lowercase()}|${it.artistName.lowercase()}|${it.durationSec.toInt()}|${it.hasSynced}" }
                .take(5)

            if (deduped.isNotEmpty()) {
                cache.put(cacheKey, deduped)
            }
            deduped
        }
    }

    private fun queryLrcLibCandidates(query: String, targetDurationSec: Double): List<LyricsResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = httpGet("https://lrclib.net/api/search?q=$encoded") ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        if (arr.length() == 0) return emptyList()

        val scored = mutableListOf<Pair<Int, LyricsResult>>()
        val limit = minOf(arr.length(), 12)
        for (i in 0 until limit) {
            val obj = arr.optJSONObject(i) ?: continue
            val syncedRaw = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plainRaw = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val parsedSynced = if (syncedRaw != null) parseLrc(syncedRaw) else emptyList()
            if (parsedSynced.isEmpty() && plainRaw.isBlank()) continue

            val dur = obj.optDouble("duration", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
            var score = 0
            if (parsedSynced.isNotEmpty()) score += 120
            if (targetDurationSec > 10.0 && dur > 10.0) {
                val diff = abs(dur - targetDurationSec)
                score += when {
                    diff <= 2.5 -> 90
                    diff <= 6.0 -> 60
                    diff <= 15.0 -> 25
                    diff <= 35.0 -> 0
                    else -> -35
                }
            }
            score -= i * 2

            scored.add(
                score to LyricsResult(
                    trackName = obj.optString("trackName").ifBlank { query },
                    artistName = obj.optString("artistName").orEmpty(),
                    syncedLines = parsedSynced,
                    plainLyrics = plainRaw.trim(),
                    source = "LRCLIB",
                    durationSec = dur
                )
            )
        }
        return scored.sortedByDescending { it.first }.map { it.second }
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
        // Respect standard [offset:±ms] header if present in LRC
        val globalOffsetMs = LRC_OFFSET_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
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
                val totalMs = ((min * 60 + sec) * 1000 + ms - globalOffsetMs).coerceAtLeast(0)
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
