package com.congdu.downloadall.data

import android.net.Uri

enum class MediaType(val label: String) {
    VIDEO("Video"),
    AUDIO("Nhạc"),
    IMAGE("Ảnh")
}

enum class SavedMediaKind {
    VIDEO,
    AUDIO,
    IMAGE
}

enum class VideoQuality(
    val label: String,
    val singleFormatSpec: String,
    val splitVideoSpec: String
) {
    BEST(
        label = "Tốt nhất",
        singleFormatSpec = "best[ext=mp4]/best",
        splitVideoSpec = "bestvideo[ext=mp4][vcodec^=avc1]/bestvideo[ext=mp4]/bestvideo[vcodec^=vp9]"
    ),
    Q4K(
        label = "4K (2160p)",
        singleFormatSpec = "best[height<=2160][ext=mp4]/best[height<=2160]/best",
        splitVideoSpec = "bestvideo[height<=2160][ext=mp4]/bestvideo[height<=2160][vcodec^=vp9]/bestvideo[height<=2160]"
    ),
    Q2K(
        label = "2K (1440p)",
        singleFormatSpec = "best[height<=1440][ext=mp4]/best[height<=1440]/best",
        splitVideoSpec = "bestvideo[height<=1440][ext=mp4]/bestvideo[height<=1440][vcodec^=vp9]/bestvideo[height<=1440]"
    ),
    Q1080(
        label = "1080p",
        singleFormatSpec = "best[height<=1080][ext=mp4]/best[height<=1080]/best",
        splitVideoSpec = "bestvideo[height<=1080][ext=mp4][vcodec^=avc1]/bestvideo[height<=1080][ext=mp4]"
    ),
    Q720(
        label = "720p",
        singleFormatSpec = "best[height<=720][ext=mp4]/best[height<=720]/best",
        splitVideoSpec = "bestvideo[height<=720][ext=mp4][vcodec^=avc1]/bestvideo[height<=720][ext=mp4]"
    ),
    Q480(
        label = "480p",
        singleFormatSpec = "best[height<=480][ext=mp4]/best[height<=480]/best",
        splitVideoSpec = "bestvideo[height<=480][ext=mp4][vcodec^=avc1]/bestvideo[height<=480][ext=mp4]"
    )
}

enum class AudioFormat(val label: String, val formatSpec: String) {
    ORIGINAL(
        label = "Cao nhất (Opus ~160k / 256k)",
        formatSpec = "bestaudio[abr>=140][vcodec=none]/bestaudio[ext=webm][vcodec=none]/bestaudio[vcodec=none]/bestaudio/best"
    ),
    M4A(
        label = "M4A (128k • Tương thích mọi máy)",
        formatSpec = "bestaudio[ext=m4a][vcodec=none]/bestaudio[acodec^=mp4a][vcodec=none]/bestaudio[vcodec=none]/bestaudio/best"
    )
}

data class DownloadRequestConfig(
    val url: String,
    val mediaType: MediaType = MediaType.VIDEO,
    val videoQuality: VideoQuality = VideoQuality.BEST,
    val audioFormat: AudioFormat = AudioFormat.ORIGINAL,
    val downloadPlaylist: Boolean = false,
    val useAria2c: Boolean = true,
    val useCookies: Boolean = true,
    val selectedImageUrls: List<String> = emptyList()
)

sealed interface DownloadTaskState {
    data object Idle : DownloadTaskState
    data class Running(
        val url: String,
        val progress: Float,
        val etaSeconds: Long,
        val statusLine: String
    ) : DownloadTaskState

    data class Success(
        val fileCount: Int,
        val summary: String
    ) : DownloadTaskState

    data class Failed(
        val message: String
    ) : DownloadTaskState

    data object Cancelled : DownloadTaskState
}

data class DownloadedMediaItem(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val kind: SavedMediaKind,
    val mimeType: String,
    val durationMs: Long = 0L,
    val isFromDevice: Boolean = false,
    val onlineSourceUrl: String? = null,
    val onlineAuthor: String? = null,
    val onlineThumbnailUrl: String? = null,
    val onlineDurationText: String? = null
) {
    val isOnlineStream: Boolean
        get() = !onlineSourceUrl.isNullOrBlank()
}
