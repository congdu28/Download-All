package com.congdu.downloadall.data

import android.content.Context
import com.congdu.downloadall.DownloadAllApp
import com.congdu.downloadall.EngineState
import com.congdu.downloadall.security.AppSecurity
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class ResolvedPreviewStream(
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val isAudioOnly: Boolean = false,
    val title: String? = null,
    val qualityLabel: String? = null
)

/**
 * Resolves a direct playable progressive HTTP stream URL for instant Video / Audio previewing
 * right from a pasted link before the user downloads it.
 */
object StreamPreviewResolver {

    private val DIRECT_AUDIO_EXTS = listOf(".mp3", ".m4a", ".wav", ".ogg", ".aac", ".flac")
    private val DIRECT_VIDEO_EXTS = listOf(".mp4", ".webm", ".mkv", ".mov", ".3gp", ".m3u8")

    suspend fun resolve(
        context: Context,
        rawUrl: String,
        preferAudio: Boolean
    ): Result<ResolvedPreviewStream> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!AppSecurity.isSafeWebUrl(url)) {
            return@withContext Result.failure(IllegalArgumentException("Liên kết không hợp lệ"))
        }
        val lower = url.lowercase()
        val pathLower = lower.substringBefore("?")

        // 1. Direct media link -> instant preview
        if (DIRECT_AUDIO_EXTS.any { pathLower.endsWith(it) }) {
            return@withContext Result.success(
                ResolvedPreviewStream(streamUrl = url, isAudioOnly = true)
            )
        }
        if (DIRECT_VIDEO_EXTS.any { pathLower.endsWith(it) }) {
            return@withContext Result.success(
                ResolvedPreviewStream(streamUrl = url, isAudioOnly = preferAudio)
            )
        }

        // 2. TikTok direct fast path (~0.3s, bypasses yt-dlp IP block!)
        if (TikTokDownloader.isTikTokUrl(url)) {
            TikTokDownloader.fetchMeta(url)?.let { meta ->
                val chosenUrl = if (preferAudio) {
                    meta.musicUrl ?: meta.playUrl ?: meta.hdPlayUrl
                } else {
                    meta.playUrl ?: meta.hdPlayUrl ?: meta.musicUrl
                }
                if (!chosenUrl.isNullOrBlank() && chosenUrl.startsWith("http")) {
                    val isAudio = preferAudio && chosenUrl == meta.musicUrl
                    return@withContext Result.success(
                        ResolvedPreviewStream(
                            streamUrl = chosenUrl,
                            headers = mapOf(
                                "User-Agent" to "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                            ),
                            isAudioOnly = isAudio,
                            title = meta.title
                        )
                    )
                }
            }
        }

        // 3. Universal yt-dlp single-stream resolver (YouTube, Facebook, Instagram, X, Threads, SoundCloud, etc.)
        if (DownloadAllApp.engineState.value !is EngineState.Ready) {
            return@withContext Result.failure(IllegalStateException("Lõi xử lý đang khởi tạo, vui lòng thử lại sau vài giây"))
        }

        val isYouTube = lower.contains("youtube.com") || lower.contains("youtu.be")
        val formatSelector = if (preferAudio) {
            // Prioritize highest-bitrate Opus (~160k/256k, natively supported on Android 8+) matching downloaded audio quality!
            "bestaudio[abr>=140][vcodec=none]/bestaudio[ext=webm][vcodec=none]/bestaudio[ext=m4a][vcodec=none]/bestaudio[vcodec=none]/bestaudio/best"
        } else {
            // Single progressive stream (video+audio muxed) so Android MediaPlayer plays picture + sound seamlessly
            "best[ext=mp4][vcodec!=none][acodec!=none][height<=720]/best[vcodec!=none][acodec!=none][height<=720]/best[ext=mp4][vcodec!=none][acodec!=none]/best[vcodec!=none][acodec!=none]/best"
        }

        val attempts: List<String?> = if (isYouTube) {
            listOf("youtube:player_client=tv_simply,android_vr", null, "youtube:player_client=ios,mweb")
        } else {
            listOf(null)
        }

        var lastError: Throwable? = null
        for (extractorArg in attempts) {
            val result = runCatching {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--skip-download")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                    addOption("--socket-timeout", "10")
                    addOption("--force-ipv4")
                    addOption("-f", formatSelector)
                    if (extractorArg != null) {
                        addOption("--extractor-args", extractorArg)
                    }
                    if (!isYouTube && CookieStorage.hasCookies(context)) {
                        addOption("--cookies", CookieStorage.getCookiesFile(context).absolutePath)
                    }
                }
                val response = YoutubeDL.getInstance().execute(req)
                val outText = response.out.orEmpty().trim()
                val jsonStart = outText.indexOf('{')
                if (jsonStart < 0) {
                    throw IllegalStateException("Không đọc được thông tin luồng phát từ liên kết này")
                }
                val root = JSONObject(outText.substring(jsonStart))
                var directUrl = root.optString("url").takeIf { it.startsWith("http") }
                var headersObj = root.optJSONObject("http_headers")
                var chosenObj: JSONObject = root

                if (directUrl == null) {
                    val reqFormats = root.optJSONArray("requested_formats")
                    if (reqFormats != null && reqFormats.length() > 0) {
                        val picked = reqFormats.getJSONObject(0)
                        directUrl = picked.optString("url").takeIf { it.startsWith("http") }
                        headersObj = picked.optJSONObject("http_headers") ?: headersObj
                        chosenObj = picked
                    }
                }

                val finalUrl = directUrl
                    ?: throw IllegalStateException("Không lấy được luồng phát trực tiếp từ liên kết này")

                val abr = chosenObj.optDouble("abr", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                    ?: chosenObj.optDouble("tbr", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                    ?: 0.0
                val rawCodec = chosenObj.optString("acodec").lowercase()
                val codecLabel = when {
                    rawCodec.contains("opus") -> "Opus"
                    rawCodec.contains("mp4a") || rawCodec.contains("aac") -> "AAC"
                    rawCodec.contains("mp3") -> "MP3"
                    rawCodec.contains("flac") -> "FLAC"
                    rawCodec.contains("vorbis") -> "OGG"
                    else -> ""
                }
                val qualityLabel = if (preferAudio) {
                    val kbps = abr.toInt()
                    when {
                        codecLabel.isNotEmpty() && kbps > 0 -> "$codecLabel ${kbps}k"
                        kbps > 0 -> "${kbps}k"
                        codecLabel.isNotEmpty() -> codecLabel
                        else -> null
                    }
                } else null

                val headers = mutableMapOf<String, String>()
                if (headersObj != null) {
                    val keys = headersObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = headersObj.optString(k)
                        if (v.isNotBlank()) headers[k] = v
                    }
                }

                ResolvedPreviewStream(
                    streamUrl = finalUrl,
                    headers = headers,
                    isAudioOnly = preferAudio,
                    title = root.optString("title").takeIf { it.isNotBlank() },
                    qualityLabel = qualityLabel
                )
            }
            if (result.isSuccess) return@withContext result
            lastError = result.exceptionOrNull()
        }

        Result.failure(
            lastError ?: IllegalStateException("Không thể phát xem trước liên kết này. Bạn vẫn có thể bấm Tải về bình thường.")
        )
    }
}
